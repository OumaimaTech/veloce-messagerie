package ma.ensi.messagerie.client.integration;

import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.ResumeConversation;
import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.DetailsMessage;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;
import ma.ensi.messagerie.commun.protocole.DonneesPiece;
import ma.ensi.messagerie.commun.protocole.Reponse;
import java.util.HashMap;
import ma.ensi.messagerie.client.appels.GestionnaireAppels;
import ma.ensi.messagerie.client.reseau.ClientServiceImpl;
import ma.ensi.messagerie.client.reseau.ConfigurationClient;
import ma.ensi.messagerie.client.reseau.FabriqueAudio;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.FacadeClient;
import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.service.ClientListener;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.Discussion;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.video.FabriqueSessionVideo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Traduit entre les écrans (FacadeClient) et le client réseau (ClientService).
 * Les appels réseau bloquants passent un par un, dans l'ordre, par le thread « facade-reseau ».
 */
public class FacadeReseau implements FacadeClient, ClientListener {

    @FunctionalInterface
    private interface Action {
        void executer() throws ServiceClientException;
    }

    @FunctionalInterface
    private interface Question<T> {
        T poser() throws ServiceClientException;
    }

    private final ClientServiceImpl client;
    private final GestionnaireAppels appels;
    private final ExecutorService commandes = fileDAttente("facade-reseau");
    /** À part : un gros fichier ne retarde pas l'envoi des messages. */
    private final ExecutorService telechargements = fileDAttente("facade-telechargements");
    private final AtomicLong compteur = new AtomicLong();

    private volatile EcouteurFacade ecouteur = new EcouteurFacade() {};
    private volatile String hote = "";
    private volatile int port;

    private final Map<String, Contact> contacts = new LinkedHashMap<>();
    private final List<MessageChat> recusAvantOuverture = new ArrayList<>();
    /** Dernier message compté à la connexion, par contact : au-delà, un message reçu est nouveau. */
    private final Map<String, Long> dejaComptes = new HashMap<>();
    private final Map<Long, MessageChat.Statut> accusesPendantEnvoi = new HashMap<>();
    /** Changements de groupes arrivés pendant l'ouverture de la session. */
    private final List<Runnable> avantOuverture = new ArrayList<>();
    private final Map<String, Long> versionsPhotos = new HashMap<>();
    private boolean envoiEnCours;
    private boolean sessionOuverte;

    private static ExecutorService fileDAttente(String nom) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, nom);
            t.setDaemon(true);
            return t;
        });
    }

    public FacadeReseau() {
        this(null);
    }

    public FacadeReseau(FabriqueAudio audio) {
        this(audio, null);
    }

    /**
     * @param audio   périphériques audio à utiliser, ou null pour ceux du PC
     * @param cameras caméras à utiliser, ou null pour la webcam du PC
     *                (la mire de test avec -Dveloce.camera=factice, utile pour deux clients sur un même PC)
     */
    public FacadeReseau(FabriqueAudio audio, FabriqueSessionVideo cameras) {
        FabriqueSessionVideo images = cameras != null ? cameras
                : "factice".equals(System.getProperty("veloce.camera")) ? FabriqueSessionVideo.factice()
                : FabriqueSessionVideo.systeme();
        FabriqueAudio fabrique = audio != null ? audio : FabriqueAudio.systeme(t -> ecouteur.onInformation(t));
        client = new ClientServiceImpl(ConfigurationClient.parDefaut(), this,
                TlsSupport.contexteClientParDefaut(), fabrique);
        appels = new GestionnaireAppels(client, images, ecouteur);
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
        List<ResumeConversation> conversations = client.conversations();
        List<UtilisateurConnecte> repertoire = commander(new Commande.Repertoire()).connectes();
        synchronized (this) {
            sessionOuverte = true;
            for (ResumeConversation r : conversations) {
                if (r.dernier() != null) dejaComptes.put(r.contact().nomUtilisateur(), r.dernier().id());
            }
            ecouteur.onConnexionReussie(new Contact(nomUtilisateur, nomComplet, true));
            conversations.forEach(this::appliquer);
            publierRepertoire(repertoire);
            for (ResumeConversation r : conversations) {
                String contact = r.contact().nomUtilisateur();
                if (r.dernier() != null) ecouteur.onHistorique(contact, List.of(versChat(r.dernier())), true);
                if (r.nonLus() > 0) ecouteur.onNonLus(contact, r.nonLus());
            }
            recusAvantOuverture.stream().filter(this::estNouveau).forEach(ecouteur::onMessageRecu);
            recusAvantOuverture.clear();
            avantOuverture.forEach(Runnable::run);
            avantOuverture.clear();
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
        envoiEnCours = false;
        contacts.clear();
        recusAvantOuverture.clear();
        dejaComptes.clear();
        avantOuverture.clear();
        versionsPhotos.clear();
        accusesPendantEnvoi.clear();
    }

    @Override
    public void onReconnexion(boolean reussie) {
        if (!reussie) return;
        ecouteur.onInformation("Connexion rétablie.");
        // Un groupe a pu changer pendant la coupure.
        agir("Discussions non actualisées : ", () -> client.conversations().forEach(this::appliquer));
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
                demanderPhoto(u);
                if (u.nomUtilisateur().equals(client.nomUtilisateurCourant())) continue;
                contacts.put(u.nomUtilisateur(), new Contact(u.nomUtilisateur(), u.nomComplet(), u.enLigne()));
            }
            if (!sessionOuverte) return;
            ecouteur.onListeUtilisateurs(List.copyOf(contacts.values()));
        }
    }

    // ---- Messages ----

    @Override
    public MessageChat envoyer(String conversation, String texte, DonneesFichier fichier, MessageChat reponseA,
                               Contact contact) {
        DetailsMessage details = new DetailsMessage(
                fichier == null ? null : new DonneesPiece(fichier.nom(), fichier.type(), fichier.contenu().length),
                reponseA == null ? 0L : Long.parseLong(reponseA.id()),
                reponseA == null ? "" : reponseA.expediteur(), reponseA == null ? "" : reponseA.resume(),
                contact == null ? "" : contact.nomUtilisateur(), false, false, false, List.of());
        MessageChat m = new MessageChat("local-" + compteur.incrementAndGet(), client.nomUtilisateurCourant(),
                conversation, contact == null ? texte : contact.nomComplet(), Instant.now(),
                MessageChat.Statut.ENVOYE, details);
        commandes.execute(() -> {
            synchronized (this) {
                envoiEnCours = true;
                accusesPendantEnvoi.clear();
            }
            try {
                DonneesMessage enregistre = commander(new Commande.Envoyer(conversation, texte, fichier,
                        details.reponseA(), details.contact())).donneesMessage();
                synchronized (this) {
                    envoiEnCours = false;
                    MessageChat confirme = versChat(enregistre);
                    MessageChat.Statut accuse = accusesPendantEnvoi.get(enregistre.id());
                    ecouteur.onMessageConfirme(m.id(), accuse == null ? confirme : confirme.avecStatut(accuse));
                }
            } catch (ServiceClientException e) {
                ecouteur.onStatutMessage(m.id(), MessageChat.Statut.ECHEC);
                ecouteur.onInformation("Message non envoyé : " + expliquer(e));
            } finally {
                synchronized (this) {
                    envoiEnCours = false;
                }
            }
        });
        return m;
    }

    @Override
    public void transferer(String messageId, List<String> conversations) {
        agir("Transfert impossible : ", () -> {
            Reponse r = commander(new Commande.Transferer(Long.parseLong(messageId), conversations));
            r.messages().forEach(d -> ecouteur.onMessageEnvoye(versChat(d)));
            ecouteur.onInformation(conversations.size() == 1 ? "Message transféré."
                    : "Message transféré à " + conversations.size() + " discussions.");
        });
    }

    @Override
    public void reagir(String messageId, String emoji) {
        modifier("Réaction impossible : ", new Commande.Reagir(Long.parseLong(messageId), emoji));
    }

    @Override
    public void epingler(String messageId, boolean actif) {
        modifier("Épinglage impossible : ", new Commande.Epingler(Long.parseLong(messageId), actif));
    }

    @Override
    public void etoiler(String messageId, boolean actif) {
        modifier("Action impossible : ", new Commande.Etoiler(Long.parseLong(messageId), actif));
    }

    private void modifier(String echec, Commande commande) {
        agir(echec, () -> ecouteur.onMessageModifie(versChat(commander(commande).donneesMessage())));
    }

    @Override
    public void onMessageModifie(DonneesMessage message) {
        ecouteur.onMessageModifie(versChat(message));
    }

    @Override
    public CompletableFuture<List<MessageChat>> messagesEpingles(String conversation) {
        return demander(commandes, "Messages épinglés indisponibles : ",
                () -> versChats(commander(new Commande.MessagesEpingles(conversation))));
    }

    @Override
    public CompletableFuture<List<MessageChat>> messagesImportants() {
        return demander(commandes, "Messages importants indisponibles : ",
                () -> versChats(commander(new Commande.MessagesEtoiles())));
    }

    @Override
    public CompletableFuture<List<MessageChat>> rechercher(String texte) {
        return demander(commandes, "Recherche impossible : ",
                () -> versChats(commander(new Commande.Rechercher(texte))));
    }

    @Override
    public CompletableFuture<byte[]> telecharger(String messageId) {
        return demander(telechargements, "Fichier indisponible : ",
                () -> commander(new Commande.Telecharger(Long.parseLong(messageId))).fichier().contenu());
    }

    private static List<MessageChat> versChats(Reponse r) {
        return r.messages().stream().map(FacadeReseau::versChat).toList();
    }

    /** Lance une action sans résultat ; un échec est expliqué à l'utilisateur. */
    private void agir(String echec, Action action) {
        demander(commandes, echec, () -> {
            action.executer();
            return null;
        });
    }

    private <T> CompletableFuture<T> demander(ExecutorService file, String echec, Question<T> question) {
        CompletableFuture<T> resultat = new CompletableFuture<>();
        file.execute(() -> {
            try {
                resultat.complete(question.poser());
            } catch (ServiceClientException e) {
                ecouteur.onInformation(echec + expliquer(e));
                resultat.completeExceptionally(e);
            }
        });
        return resultat;
    }

    /** Le serveur limite le nombre de requêtes par seconde : une rafale (photos, fichiers) attend et recommence. */
    private Reponse commander(Commande commande) throws ServiceClientException {
        try {
            return client.commander(commande);
        } catch (ServiceClientException e) {
            if (e.getCode() != CodeErreur.TROP_DE_REQUETES) throw e;
        }
        try {
            Thread.sleep(1_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return client.commander(commande);
    }

    // ---- Discussions, groupes et répertoire ----

    @Override
    public void creerGroupe(String nom, List<String> membres) {
        agir("Groupe non créé : ", () -> {
            Reponse r = commander(new Commande.CreerGroupe(nom, membres));
            r.conversations().forEach(this::appliquer);
            ecouteur.onInformation("Groupe « " + nom.strip() + " » créé.");
        });
    }

    @Override
    public void modifierGroupe(String groupe, Commande.ActionGroupe action, String valeur) {
        agir("Action impossible : ", () -> {
            Reponse r = commander(new Commande.ModifierGroupe(groupe, action, valeur));
            if (r.conversations().isEmpty()) onConversationSupprimee(groupe);
            else r.conversations().forEach(this::appliquer);
        });
    }

    @Override
    public void onConversationModifiee(ResumeConversation r) {
        synchronized (this) {
            if (!sessionOuverte) {
                avantOuverture.add(() -> appliquer(r));
                return;
            }
        }
        appliquer(r);
    }

    private synchronized void appliquer(ResumeConversation r) {
        Contact c = new Contact(r.contact().nomUtilisateur(), r.contact().nomComplet(), r.contact().enLigne());
        contacts.put(c.nomUtilisateur(), c);
        ecouteur.onListeUtilisateurs(List.copyOf(contacts.values()));
        ecouteur.onDiscussion(new Discussion(c, r.archivee(), r.nonLue(), r.groupe()));
        if (r.groupe() != null) r.groupe().membres().forEach(this::demanderPhoto);
        else demanderPhoto(r.contact());
    }

    @Override
    public synchronized void onConversationSupprimee(String conversation) {
        if (!sessionOuverte) {
            avantOuverture.add(() -> onConversationSupprimee(conversation));
            return;
        }
        contacts.remove(conversation);
        ecouteur.onDiscussionSupprimee(conversation);
        ecouteur.onListeUtilisateurs(List.copyOf(contacts.values()));
    }

    @Override
    public void archiver(String conversation, boolean archivee) {
        agir("Archivage impossible : ",
                () -> commander(new Commande.Regler(conversation, Commande.Reglage.ARCHIVEE, archivee)));
    }

    @Override
    public void marquerNonLue(String conversation) {
        agir("Action impossible : ",
                () -> commander(new Commande.Regler(conversation, Commande.Reglage.NON_LUE, true)));
    }

    @Override
    public void viderConversation(String conversation) {
        agir("Suppression impossible : ", () -> commander(new Commande.ViderConversation(conversation)));
    }

    @Override
    public void ajouterContact(String cle) {
        agir("Contact non ajouté : ", () -> {
            UtilisateurConnecte u = commander(new Commande.AjouterContact(cle)).utilisateur();
            chargerRepertoire();
            ecouteur.onInformation(u.nomComplet() + " est dans ton répertoire.");
        });
    }

    @Override
    public void retirerContact(String nomUtilisateur) {
        agir("Contact non retiré : ", () -> {
            commander(new Commande.RetirerContact(nomUtilisateur));
            chargerRepertoire();
        });
    }

    private void chargerRepertoire() throws ServiceClientException {
        publierRepertoire(commander(new Commande.Repertoire()).connectes());
    }

    private synchronized void publierRepertoire(List<UtilisateurConnecte> repertoire) {
        for (UtilisateurConnecte u : repertoire) {
            contacts.put(u.nomUtilisateur(), new Contact(u.nomUtilisateur(), u.nomComplet(), u.enLigne()));
            demanderPhoto(u);
        }
        ecouteur.onListeUtilisateurs(List.copyOf(contacts.values()));
        ecouteur.onRepertoire(repertoire.stream().map(UtilisateurConnecte::nomUtilisateur).collect(Collectors.toSet()));
    }

    // ---- Photos de profil ----

    @Override
    public void changerPhoto(byte[] image) {
        agir("Photo non enregistrée : ", () -> commander(new Commande.ChangerPhoto(image)));
    }

    /** Une photo n'est demandée que si sa version a changé depuis la dernière fois. */
    private synchronized void demanderPhoto(UtilisateurConnecte u) {
        String nom = u.nomUtilisateur();
        if (u.versionPhoto() == versionsPhotos.getOrDefault(nom, 0L)) return;
        versionsPhotos.put(nom, u.versionPhoto());
        if (u.versionPhoto() == 0L) {
            ecouteur.onPhoto(nom, new byte[0]);
            return;
        }
        telechargements.execute(() -> {
            try {
                ecouteur.onPhoto(nom, commander(new Commande.Photo(nom)).fichier().contenu());
            } catch (ServiceClientException e) {
                synchronized (this) {
                    versionsPhotos.remove(nom);
                }
            }
        });
    }

    @Override
    public void onMessageLivre(long idMessage) {
        accuser(idMessage, MessageChat.Statut.LIVRE);
    }

    @Override
    public void onMessageLu(long idMessage) {
        accuser(idMessage, MessageChat.Statut.LU);
    }

    /**
     * Pendant un envoi, l'accusé peut arriver avant la réponse qui donne l'identifiant du message :
     * il est gardé pour être appliqué à la confirmation.
     */
    private synchronized void accuser(long idMessage, MessageChat.Statut statut) {
        if (envoiEnCours) {
            accusesPendantEnvoi.merge(idMessage, statut, (a, b) -> a.compareTo(b) >= 0 ? a : b);
        }
        ecouteur.onStatutMessage(String.valueOf(idMessage), statut);
    }

    @Override
    public void onMessageRecu(DonneesMessage d) {
        MessageChat m = versChat(d);
        synchronized (this) {
            if (!sessionOuverte) recusAvantOuverture.add(m);
            else if (estNouveau(m)) ecouteur.onMessageRecu(m);
        }
    }

    /** Faux si le message est déjà compris dans les non lus et l'aperçu donnés à la connexion. */
    private boolean estNouveau(MessageChat m) {
        return Long.parseLong(m.id()) > dejaComptes.getOrDefault(m.conversation(client.nomUtilisateurCourant()), 0L);
    }

    private static MessageChat versChat(DonneesMessage d) {
        boolean supprime = DonneesMessage.STATUT_SUPPRIME.equals(d.statut());
        return new MessageChat(String.valueOf(d.id()), d.expediteur(), d.destinataire(), d.contenu(),
                Instant.ofEpochMilli(d.dateEnvoi()),
                supprime ? MessageChat.Statut.SUPPRIME : MessageChat.Statut.valueOf(d.statut()), d.details());
    }

    @Override
    public void marquerConversationLue(String contact) {
        commandes.execute(() -> {
            try {
                client.marquerConversationLue(contact);
            } catch (ServiceClientException e) {
                // Le serveur gardera ces messages comme non lus jusqu'à la prochaine ouverture.
            }
        });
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
    public void supprimerPourTous(String messageId) {
        commandes.execute(() -> {
            try {
                client.supprimerMessage(Long.parseLong(messageId));
                ecouteur.onMessageSupprime(messageId);
            } catch (ServiceClientException e) {
                ecouteur.onInformation("Suppression impossible : " + expliquer(e));
            } catch (NumberFormatException e) {
                ecouteur.onInformation("Suppression impossible : le message n'est pas encore enregistré.");
            }
        });
    }

    @Override
    public void onMessageSupprime(long idMessage) {
        String id = String.valueOf(idMessage);
        synchronized (this) {
            recusAvantOuverture.replaceAll(m -> m.id().equals(id) ? m.supprime() : m);
            if (sessionOuverte) ecouteur.onMessageSupprime(id);
        }
    }

    @Override
    public void supprimerPourMoi(String messageId) {
        commandes.execute(() -> {
            try {
                client.masquerMessage(Long.parseLong(messageId));
            } catch (ServiceClientException e) {
                ecouteur.onInformation("Suppression non enregistrée : " + expliquer(e));
            } catch (NumberFormatException e) {
                // Message jamais parti : le serveur ne le connaît pas.
            }
        });
    }

    @Override
    public void chargerHistorique(String contact) {
        demanderHistorique(contact, 0L);
    }

    @Override
    public void chargerPlusAncien(String contact, String avantMessageId) {
        demanderHistorique(contact, Long.parseLong(avantMessageId));
    }

    private void demanderHistorique(String contact, long avantId) {
        commandes.execute(() -> {
            try {
                List<MessageChat> page = client.historique(contact, avantId).stream()
                        .map(FacadeReseau::versChat).toList();
                ecouteur.onHistorique(contact, page, page.size() == ConstantesProtocole.TAILLE_PAGE_HISTORIQUE);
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
    @Override public void couperCamera(boolean coupee) { appels.couperCamera(coupee); }
    @Override public boolean cameraCoupee() { return appels.cameraCoupee(); }
    @Override public boolean videoDisponible() { return true; }

    @Override
    public void close() {
        appels.close();
        commandes.shutdownNow();
        telechargements.shutdownNow();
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
            case MESSAGE_INTROUVABLE -> "le serveur ne connaît plus ce message.";
            case CONNEXION_ECHOUEE -> "Serveur injoignable sur " + hote + ":" + port + ". Vérifie qu'il est démarré.";
            case CONNEXION_PERDUE, NON_AUTHENTIFIE -> "Connexion au serveur perdue.";
            case SESSION_REMPLACEE -> "Ton compte vient d'être ouvert sur un autre appareil.";
            case ERREUR_INTERNE -> "Le serveur a rencontré un problème. Réessaie.";
            case DELAI_DEPASSE -> "Le serveur ne répond pas.";
            default -> message;
        };
    }
}
