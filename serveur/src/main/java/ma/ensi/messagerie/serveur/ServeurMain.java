package ma.ensi.messagerie.serveur;

import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import ma.ensi.messagerie.messagerie.service.ServiceMessagerie;
import ma.ensi.messagerie.serveur.reseau.GestionnaireCodesSms;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.serveur.notification.Notificateur;
import ma.ensi.messagerie.serveur.notification.NotificateurWebhook;
import ma.ensi.messagerie.serveur.persistance.DepotComptes;
import ma.ensi.messagerie.serveur.persistance.DepotComptesSqlite;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.FournisseurSmsConsole;
import ma.ensi.messagerie.serveur.reseau.FournisseurSmsHttp;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.ServiceSms;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import java.net.URI;
import java.nio.file.Path;

public final class ServeurMain {

    private static final Logger LOG = LoggerFactory.getLogger(ServeurMain.class);

    private ServeurMain() {
    }

    public static void main(String[] args) throws InterruptedException {
        int port = ConfigurationServeur.parDefaut().port();
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        ConfigurationServeur configuration = ConfigurationServeur.parDefaut().avecPort(port);
        SSLContext contexteTls = TlsSupport.contexteServeurParDefaut();
        ServiceSms serviceSms = creerServiceSms();
        String base = valeurConfiguration("messagerie.bdd", "MESSAGERIE_BDD");
        Path fichier = Path.of(base.isBlank() ? "messagerie.db" : base).toAbsolutePath();
        DepotComptes depot = new DepotComptesSqlite(fichier.toString());
        GestionnaireAuthentification authentification =
                new GestionnaireAuthentification(configuration.iterationsPbkdf2(), depot);
        LOG.info("Base de donnees {} : {} compte(s)", fichier, authentification.nombreComptes());
        ConnectionBDD baseMessages = new ConnectionBDD(fichier.toString());
        Serveur serveur = new Serveur(contexteTls, configuration, authentification, serviceSms,
                new GestionnaireCodesSms(), new ServiceMessagerie(baseMessages));
        Notificateur notificateur = creerNotificateur();
        serveur.definirNotificateur(notificateur);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            serveur.arreter();
            notificateur.close();
            baseMessages.close();
            depot.close();
        }, "serveur-arret"));
        serveur.demarrer();
        LOG.info("Serveur pret : port={}, portAudio={}, maxClients={}, maxRequetesParSeconde={}", serveur.getPort(),
                serveur.getAudio().getPort(), configuration.maxClients(), configuration.maxRequetesParSeconde());
        serveur.attendreArret();
    }

    private static Notificateur creerNotificateur() {
        String adresse = valeurConfiguration("messagerie.webhook.url", "MESSAGERIE_WEBHOOK_URL");
        if (adresse.isBlank()) {
            return Notificateur.AUCUN;
        }
        try {
            NotificateurWebhook webhook = new NotificateurWebhook(adresse,
                    valeurConfiguration("messagerie.webhook.secret", "MESSAGERIE_WEBHOOK_SECRET"));
            LOG.info("Notifications webhook envoyees a {}", webhook.hote());
            return webhook;
        } catch (IllegalArgumentException e) {
            LOG.error("Webhook ignore : l'adresse doit commencer par https:// (http:// pour localhost)");
            return Notificateur.AUCUN;
        }
    }

    private static ServiceSms creerServiceSms() {
        String url = valeurConfiguration("messagerie.sms.url", "MESSAGERIE_SMS_URL");
        if (url.isBlank()) {
            LOG.info("Service SMS en mode console de developpement");
            return new FournisseurSmsConsole();
        }
        String cle = valeurConfiguration("messagerie.sms.cle", "MESSAGERIE_SMS_CLE");
        String expediteur = valeurConfiguration("messagerie.sms.expediteur", "MESSAGERIE_SMS_EXPEDITEUR");
        LOG.info("Service SMS configure via une passerelle HTTP");
        return new FournisseurSmsHttp(URI.create(url), cle, expediteur);
    }

    private static String valeurConfiguration(String propriete, String variableEnvironnement) {
        String valeur = System.getProperty(propriete);
        if (valeur == null || valeur.isBlank()) {
            valeur = System.getenv(variableEnvironnement);
        }
        return valeur == null ? "" : valeur.trim();
    }
}
