package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.ClientListener;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.FournisseurSmsConsole;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.GestionnaireCodesSms;
import ma.ensi.messagerie.serveur.reseau.ServiceSms;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

final class ServeurTestSupport {

    private ServeurTestSupport() {
    }

    static ConfigurationServeur configurationRapide() {
        return new ConfigurationServeur(0, 20, 100, 60_000L, 1_000);
    }

    static Serveur demarrer(ConfigurationServeur configuration) {
        return demarrer(configuration, new FournisseurSmsConsole());
    }

    static Serveur demarrer(ConfigurationServeur configuration, ServiceSms serviceSms) {
        return demarrer(configuration, serviceSms, new GestionnaireCodesSms());
    }

    static Serveur demarrer(ConfigurationServeur configuration, ServiceSms serviceSms, GestionnaireCodesSms codesSms) {
        Serveur serveur = new Serveur(TlsSupport.contexteServeurParDefaut(), configuration,
                new GestionnaireAuthentification(configuration.iterationsPbkdf2()), serviceSms, codesSms);
        serveur.demarrer();
        return serveur;
    }

    static ConfigurationClient configurationSansReconnexion() {
        return new ConfigurationClient(false, 3, 50L, 200L, 2_000L, 60_000L);
    }

    static ConfigurationClient configurationReconnexionRapide() {
        return new ConfigurationClient(true, 8, 50L, 200L, 2_000L, 60_000L);
    }

    static void attendre(BooleanSupplier condition, long delaiMaxMs, String description) {
        long echeance = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delaiMaxMs);
        while (System.nanoTime() < echeance) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Attente interrompue : " + description, e);
            }
        }
        if (!condition.getAsBoolean()) {
            throw new AssertionError("Condition non satisfaite dans le delai : " + description);
        }
    }

    static final class EcouteurTest implements ClientListener {

        final BlockingQueue<String> connexions = new LinkedBlockingQueue<>();
        final BlockingQueue<CodeErreur> deconnexions = new LinkedBlockingQueue<>();
        final BlockingQueue<String> messagesDeconnexion = new LinkedBlockingQueue<>();
        final BlockingQueue<Boolean> reconnexions = new LinkedBlockingQueue<>();
        final BlockingQueue<DonneesMessage> messages = new LinkedBlockingQueue<>();
        final BlockingQueue<Long> livres = new LinkedBlockingQueue<>();
        final BlockingQueue<Long> lus = new LinkedBlockingQueue<>();
        final BlockingQueue<DonneesSignalAppel> signaux = new LinkedBlockingQueue<>();
        final BlockingQueue<String> codesSmsEnvoyes = new LinkedBlockingQueue<>();
        final BlockingQueue<String> telephonesVerifies = new LinkedBlockingQueue<>();
        final AtomicReference<List<UtilisateurConnecte>> derniersConnectes = new AtomicReference<>(List.of());
        final AtomicInteger notificationsListe = new AtomicInteger();
        final CountDownLatch premiereListe = new CountDownLatch(1);
        final CopyOnWriteArrayList<List<UtilisateurConnecte>> historiques = new CopyOnWriteArrayList<>();

        @Override
        public void onConnexion(String nomUtilisateur) {
            connexions.offer(nomUtilisateur);
        }

        @Override
        public void onDeconnexion(CodeErreur raison, String message) {
            deconnexions.offer(raison == null ? CodeErreur.CONNEXION_PERDUE : raison);
            messagesDeconnexion.offer(message == null ? "" : message);
        }

        @Override
        public void onReconnexion(boolean reussie) {
            reconnexions.offer(reussie);
        }

        @Override
        public void onMessageRecu(DonneesMessage message) {
            messages.offer(message);
        }

        @Override
        public void onMessageLivre(long idMessage) {
            livres.offer(idMessage);
        }

        @Override
        public void onMessageLu(long idMessage) {
            lus.offer(idMessage);
        }

        @Override
        public void onListeConnectes(List<UtilisateurConnecte> connectes) {
            List<UtilisateurConnecte> copie = List.copyOf(connectes);
            derniersConnectes.set(copie);
            historiques.add(copie);
            notificationsListe.incrementAndGet();
            premiereListe.countDown();
        }

        @Override
        public void onSignalAppel(DonneesSignalAppel signal) {
            signaux.offer(signal);
        }

        @Override
        public void onCodeSmsEnvoye(String numeroTelephone) {
            codesSmsEnvoyes.offer(numeroTelephone == null ? "" : numeroTelephone);
        }

        @Override
        public void onTelephoneVerifie(String numeroTelephone) {
            telephonesVerifies.offer(numeroTelephone == null ? "" : numeroTelephone);
        }

        void attendreListe(Predicate<List<UtilisateurConnecte>> predicat, long delaiMaxMs) {
            attendre(() -> predicat.test(derniersConnectes.get()), delaiMaxMs, "liste des connectes");
        }
    }
}
