package ma.ensi.messagerie.client.integration;

import ma.ensi.messagerie.client.reseau.ClientServiceImpl;
import ma.ensi.messagerie.client.appels.GestionnaireAppels;
import ma.ensi.messagerie.client.reseau.ConfigurationClient;
import ma.ensi.messagerie.client.reseau.FabriqueAudio;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.FacadeClient;
import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.ClientListener;
import ma.ensi.messagerie.video.FabriqueSessionVideo;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.commun.service.ServiceClientException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Traduit entre les écrans (FacadeClient) et le client réseau (ClientService).
 * Les appels réseau bloquants passent un par un, dans l'ordre, par le thread « facade-reseau ».
 */
public class FacadeReseau implements FacadeClient, ClientListener {

    @FunctionalInterface
    private interface Action {
        void executer() throws ServiceClientException;
    }

    private final ClientServiceImpl client;
    private final GestionnaireAppels appels;
    private final ExecutorService commandes = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "facade-reseau");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong compteur = new AtomicLong();

    private volatile EcouteurFacade ecouteur = new EcouteurFacade() {};
    private volatile String hote = "";
    private volatile int port;

    private final Map<String, Contact> contacts = new LinkedHashMap<>();
    private final List<MessageChat> recusAvantOuverture = new ArrayList<>();
    private final Set<Long> confirmes = new HashSet<>();
    private final Set<Long> lusAvantLivraison = new HashSet<>();
    private MessageChat messageEnEnvoi;
    private boolean sessionOuverte;

    public FacadeReseau() {
        this(null, FabriqueSessionVideo.systeme());
    }

    /** @param audio périphériques à utiliser, ou null pour ceux du PC */
    public FacadeReseau(FabriqueAudio audio) {
        this(audio, FabriqueSessionVideo.factice());
    }

    public FacadeReseau(FabriqueAudio audio, FabriqueSessionVideo cameras) {
        FabriqueAudio fabrique = audio != null ? audio : FabriqueAudio.systeme(t -> ecouteur.onInformation(t));
        client = new ClientServiceImpl(ConfigurationClient.parDefaut(), this,
                TlsSupport.contexteClientParDefaut(), fabrique);
        appels = new GestionnaireAppels(client, cameras, ecouteur);
    }

    @Override
    public void setListener(EcouteurFacade listener) {
        ecouteur = listener;
        appels.setListener(listener);
    }

    // ---- Connexion ----

    @Override
    public void seConnecter(String hote, int port, String numero, String motDePasse) {
        authentifier(() -> {
            assurerConnexion(hote, port);
            client.authentifierParTelephone(numero, motDePasse);
            ouvrirSession();
        });
    }

    @Override
    public void inscrire(String hote, int port, String prenom, String nom, String numero, String motDePasse) {
        authentifier(() -> {
            assurerConnexion(hote, port);
            client.creerCompte(prenom, nom, motDePasse, numero);
            client.authentifierParTelephone(numero, motDePasse);
            ouvrirSession();
        });
    }

    private void authentifier(Action action) {
        commandes.execute(() -> {
            try {
                action.executer();
            } catch (ServiceClientException e) {
                ecouteur.onConnexionEchouee(expliquer(e));
            }
        });
    }

    private void assurerConnexion(String nouvelHote, int nouveauPort) throws ServiceClientException {
        boolean memeServeur = nouvelHote.equals(hote) && nouveauPort == port;
        if (client.estConnecte() && !client.estAuthentifie() && memeServeur) return;
        client.deconnecter();
        reinitialiser();
        hote = nouvelHote;
        port = nouveauPort;
        client.connecter(nouvelHote, nouveauPort);
    }

    private void ouvrirSession() throws ServiceClientException {
        String nomUtilisateur = client.nomUtilisateurCourant();
        String nomComplet = client.nomCompletCourant();
        if (!client.estAuthentifie() || nomUtilisateur == null) {
            throw new ServiceClientException(CodeErreur.CONNEXION_PERDUE, "Session perdue");
        }
        synchronized (this) {
            sessionOuverte = true;
            ecouteur.onConnexionReussie(new Contact(nomUtilisateur, nomComplet, true));
            ecouteur.onListeUtilisateurs(List.copyOf(contacts.values()));
            recusAvantOuverture.forEach(ecouteur::onMessageRecu);
            recusAvantOuverture.clear();
        }
    }

    @Override
    public void deconnecter() {
        reinitialiser();
        client.deconnecter();
    }

    private synchronized void reinitialiser() {
        sessionOuverte = false;
        appels.onDeconnexion(null, "Session terminée");
        messageEnEnvoi = null;
        contacts.clear();
        recusAvantOuverture.clear();
        confirmes.clear();
        lusAvantLivraison.clear();
    }

    @Override
    public void onReconnexion(boolean reussie) {
        if (reussie) ecouteur.onInformation("Connexion rétablie.");
    }

    @Override
    public void onDeconnexion(CodeErreur raison, String message) {
        boolean prevenir;
        synchronized (this) {
            prevenir = sessionOuverte;
        }
        reinitialiser();
        if (prevenir) ecouteur.onDeconnexion(expliquer(raison, message));
    }

    // ---- Présence ----

    @Override
    public void onListeConnectes(List<UtilisateurConnecte> connectes) {
        synchronized (this) {
            contacts.replaceAll((nom, c) -> c.avecPresence(false));
            for (UtilisateurConnecte u : connectes) {
                if (u.nomUtilisateur().equals(client.nomUtilisateurCourant())) continue;
                contacts.put(u.nomUtilisateur(), new Contact(u.nomUtilisateur(), u.nomComplet(), u.enLigne()));
            }
            if (!sessionOuverte) return;
            ecouteur.onListeUtilisateurs(List.copyOf(contacts.values()));
        }
    }

    // ---- Messages ----

    @Override
    public MessageChat envoyerMessage(String destinataire, String texte) {
        MessageChat m = new MessageChat("local-" + compteur.incrementAndGet(), client.nomUtilisateurCourant(),
                destinataire, texte, Instant.now(), MessageChat.Statut.ENVOYE);
        commandes.execute(() -> {
            synchronized (this) {
                messageEnEnvoi = m;
            }
            try {
                client.envoyerMessage(destinataire, texte);
            } catch (ServiceClientException e) {
                ecouteur.onStatutMessage(m.id(), MessageChat.Statut.ECHEC);
                ecouteur.onInformation("Message non envoyé : " + expliquer(e));
            } finally {
                synchronized (this) {
                    messageEnEnvoi = null;
                }
            }
        });
        return m;
    }

    /**
     * Le serveur attribue l'identifiant du message et n'envoie l'accusé de livraison que pendant l'envoi.
     * Comme les messages partent un par un, cet accusé désigne toujours le message en cours d'envoi.
     */
    @Override
    public void onMessageLivre(long idMessage) {
        synchronized (this) {
            if (messageEnEnvoi == null) return;
            MessageChat m = messageEnEnvoi;
            messageEnEnvoi = null;
            confirmes.add(idMessage);
            MessageChat.Statut statut = lusAvantLivraison.remove(idMessage)
                    ? MessageChat.Statut.LU : MessageChat.Statut.LIVRE;
            ecouteur.onMessageConfirme(m.id(), new MessageChat(String.valueOf(idMessage), m.expediteur(),
                    m.destinataire(), m.texte(), m.date(), statut));
        }
    }

    @Override
    public void onMessageLu(long idMessage) {
        synchronized (this) {
            if (confirmes.contains(idMessage)) {
                ecouteur.onStatutMessage(String.valueOf(idMessage), MessageChat.Statut.LU);
            } else {
                lusAvantLivraison.add(idMessage);
            }
        }
    }

    @Override
    public void onMessageRecu(DonneesMessage d) {
        MessageChat m = new MessageChat(String.valueOf(d.id()), d.expediteur(), d.destinataire(), d.contenu(),
                Instant.ofEpochMilli(d.dateEnvoi()), MessageChat.Statut.LIVRE);
        synchronized (this) {
            if (sessionOuverte) ecouteur.onMessageRecu(m);
            else recusAvantOuverture.add(m);
        }
    }

    @Override
    public void marquerLu(String messageId) {
        commandes.execute(() -> {
            try {
                client.marquerCommeLu(Long.parseLong(messageId));
            } catch (ServiceClientException | NumberFormatException e) {
                // L'accusé de lecture est un confort : son échec ne gêne pas la conversation.
            }
        });
    }

    @Override
    public void chargerHistorique(String contact) {
        commandes.execute(() -> {
            try {
                var messages = client.historique(contact).stream()
                        .map(d -> new MessageChat(String.valueOf(d.id()), d.expediteur(), d.destinataire(),
                                d.contenu(), Instant.ofEpochMilli(d.dateEnvoi()), MessageChat.Statut.valueOf(d.statut())))
                        .toList();
                ecouteur.onHistorique(contact, messages);
            } catch (ServiceClientException e) {
                ecouteur.onInformation("Historique indisponible : " + expliquer(e));
            }
        });
    }

    /** Sans effet tant que le serveur ne propose pas la requête ECRITURE. */
    @Override
    public void signalerEcriture(String destinataire) {
    }

    // ---- Appels ----

    @Override public InfoAppel lancerAppel(String autre, boolean video) { return appels.appeler(autre, video); }
    @Override public void accepterAppel(String id) { appels.accepter(id); }
    @Override public void refuserAppel(String id) { appels.refuser(id); }
    @Override public void raccrocher(String id) { appels.raccrocher(id); }
    @Override public void couperMicro(boolean coupe) { appels.couperMicro(coupe); }
    @Override public boolean microCoupe() { return client.microphoneCoupe(); }
    @Override public void couperCamera(boolean coupe) { appels.couperCamera(coupe); }
    @Override public boolean cameraCoupee() { return appels.cameraCoupee(); }
    @Override public boolean videoDisponible() { return true; }

    @Override public void close() {
        appels.close();
        commandes.shutdownNow();
        client.close();
    }

    // ---- Erreurs ----

    private String expliquer(ServiceClientException e) {
        return expliquer(e.getCode(), e.getMessage());
    }

    private String expliquer(CodeErreur code, String message) {
        return switch (code) {
            case IDENTIFIANTS_INVALIDES -> "Numéro ou mot de passe incorrect.";
            case TELEPHONE_EXISTANT -> "Ce numéro est déjà associé à un compte.";
            case TELEPHONE_INVALIDE -> "Numéro de téléphone invalide.";
            case DESTINATAIRE_HORS_LIGNE -> "ton contact est hors ligne.";
            case DESTINATAIRE_INTROUVABLE -> "ce compte n'existe pas.";
            case CONNEXION_ECHOUEE -> "Serveur injoignable sur " + hote + ":" + port + ". Vérifie qu'il est démarré.";
            case CONNEXION_PERDUE, NON_AUTHENTIFIE -> "Connexion au serveur perdue.";
            case SESSION_REMPLACEE -> "Ton compte vient d'être ouvert sur un autre appareil.";
            case ERREUR_INTERNE -> "Le serveur a rencontré un problème. Réessaie.";
            case DELAI_DEPASSE -> "Le serveur ne répond pas.";
            default -> message;
        };
    }
}
