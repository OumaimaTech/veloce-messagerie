package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.serveur.video.ServeurVideo;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.DetailsMessage;
import ma.ensi.messagerie.commun.protocole.DonneesGroupe;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
import ma.ensi.messagerie.commun.protocole.DonneesPiece;
import ma.ensi.messagerie.commun.protocole.ResumeConversation;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.messagerie.modele.Conversation;
import ma.ensi.messagerie.messagerie.modele.Message;
import ma.ensi.messagerie.messagerie.modele.PieceJointe;
import ma.ensi.messagerie.messagerie.persistance.ActionsDao;
import ma.ensi.messagerie.messagerie.persistance.ActionsDao.Supplement;
import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import ma.ensi.messagerie.messagerie.service.ServiceMessagerie;
import ma.ensi.messagerie.serveur.notification.Notificateur;
import ma.ensi.messagerie.commun.protocole.DonneesSignalAppel;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSocket;
import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class Serveur implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Serveur.class);
    private static final int TAILLE_FILE_ATTENTE_CONNEXIONS = 128;
    private static final int LONGUEUR_EXTRAIT = 120;

    private final ConfigurationServeur configuration;
    private final GestionnaireAuthentification authentification;
    private final ServiceMessagerie messagerie;
    private volatile Notificateur notificateur = Notificateur.AUCUN;
    private final GestionnaireSessions sessions;
    private final ServiceSms serviceSms;
    private final GestionnaireCodesSms codesSms;
    private final ServeurAudio audio;
    private final ServeurVideo video;
    private final SSLContext contexteTls;
    private final Map<String, ClientHandler> clientsConnectes = new ConcurrentHashMap<>();
    private final Set<ClientHandler> handlersActifs = ConcurrentHashMap.newKeySet();
    private final Semaphore placesDisponibles;
    private final ExecutorService executeur;
    private final AtomicBoolean demarre = new AtomicBoolean(false);
    private final AtomicBoolean arrete = new AtomicBoolean(false);
    private final CountDownLatch latchArret = new CountDownLatch(1);
    private final Object verrouSessions = new Object();

    private volatile SSLServerSocket serverSocket;
    private volatile Thread threadAcceptation;

    public Serveur(SSLContext contexteTls, ConfigurationServeur configuration) {
        this(contexteTls, configuration, new GestionnaireAuthentification(configuration.iterationsPbkdf2()));
    }

    public Serveur(SSLContext contexteTls, ConfigurationServeur configuration,
                   GestionnaireAuthentification authentification) {
        this(contexteTls, configuration, authentification, new FournisseurSmsConsole());
    }

    public Serveur(SSLContext contexteTls, ConfigurationServeur configuration,
                   GestionnaireAuthentification authentification, ServiceSms serviceSms) {
        this(contexteTls, configuration, authentification, serviceSms, new GestionnaireCodesSms());
    }

    public Serveur(SSLContext contexteTls, ConfigurationServeur configuration,
                   GestionnaireAuthentification authentification, ServiceSms serviceSms,
                   GestionnaireCodesSms codesSms) {
        this(contexteTls, configuration, authentification, serviceSms, codesSms,
                new ServiceMessagerie(ConnectionBDD.enMemoire()));
    }

    public Serveur(SSLContext contexteTls, ConfigurationServeur configuration,
                   GestionnaireAuthentification authentification, ServiceSms serviceSms,
                   GestionnaireCodesSms codesSms, ServiceMessagerie messagerie) {
        this.messagerie = Objects.requireNonNull(messagerie, "messagerie");
        this.contexteTls = Objects.requireNonNull(contexteTls, "contexteTls");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.authentification = Objects.requireNonNull(authentification, "authentification");
        this.serviceSms = Objects.requireNonNull(serviceSms, "serviceSms");
        this.codesSms = Objects.requireNonNull(codesSms, "codesSms");
        this.sessions = new GestionnaireSessions();
        this.audio = new ServeurAudio(configuration.portAudio());
        this.video = new ServeurVideo(Integer.getInteger("veloce.portVideo",
                configuration.portAudio() == 0 ? 0 : configuration.portAudio() + 1));
        this.placesDisponibles = new Semaphore(configuration.maxClients());
        this.executeur = Executors.newFixedThreadPool(configuration.maxClients(), fabriqueThreads());
    }

    public void demarrer() {
        if (!demarre.compareAndSet(false, true)) {
            throw new IllegalStateException("Le serveur est deja demarre");
        }
        SSLServerSocket socket = null;
        try {
            SSLServerSocketFactory fabrique = contexteTls.getServerSocketFactory();
            socket = (SSLServerSocket) fabrique.createServerSocket();
            socket.setReuseAddress(true);
            socket.setEnabledProtocols(TlsSupport.protocolesAutorises(socket.getSupportedProtocols()));
            socket.setNeedClientAuth(false);
            socket.bind(new InetSocketAddress(System.getProperty("veloce.ecoute", "127.0.0.1"), configuration.port()), TAILLE_FILE_ATTENTE_CONNEXIONS);
            serverSocket = socket;
            audio.demarrer();
            video.demarrer();
        } catch (IOException | RuntimeException e) {
            fermerSilencieusement(socket);
            serverSocket = null;
            audio.arreter();
            video.arreter();
            demarre.set(false);
            throw new IllegalStateException(
                    "Impossible de demarrer le serveur TLS sur le port " + configuration.port(), e);
        }
        Thread acceptation = new Thread(this::boucleAcceptation, "serveur-acceptation");
        acceptation.setDaemon(true);
        threadAcceptation = acceptation;
        acceptation.start();
        LOG.info("Serveur TLS demarre sur le port {}", getPort());
    }

    private void boucleAcceptation() {
        while (!arrete.get()) {
            try {
                accepterClient();
            } catch (SocketException e) {
                if (!arrete.get()) {
                    LOG.warn("Socket serveur interrompue : {}", e.getMessage());
                }
                break;
            } catch (IOException e) {
                if (!arrete.get()) {
                    LOG.warn("Echec d'acceptation d'un client : {}", e.getMessage());
                }
            }
        }
    }

    public void accepterClient() throws IOException {
        SSLServerSocket socketServeur = serverSocket;
        if (socketServeur == null) {
            throw new IOException("Le serveur n'est pas demarre");
        }
        SSLSocket socket = (SSLSocket) socketServeur.accept();
        if (!placesDisponibles.tryAcquire()) {
            LOG.warn("Connexion refusee : limite de {} clients atteinte", configuration.maxClients());
            fermerSilencieusement(socket);
            return;
        }
        ClientHandler handler = null;
        try {
            socket.setTcpNoDelay(true);
            handler = new ClientHandler(this, socket, configuration, authentification, sessions);
            handlersActifs.add(handler);
            executeur.execute(handler);
        } catch (RejectedExecutionException e) {
            if (handler != null) {
                handlersActifs.remove(handler);
            }
            placesDisponibles.release();
            fermerSilencieusement(socket);
        } catch (RuntimeException e) {
            if (handler != null) {
                handlersActifs.remove(handler);
            }
            placesDisponibles.release();
            fermerSilencieusement(socket);
            throw e;
        }
    }

    void retirerHandler(ClientHandler handler) {
        if (handlersActifs.remove(handler)) {
            placesDisponibles.release();
        }
    }

    public boolean connecterUtilisateur(ClientHandler handler, UtilisateurAuthentifie profil) {
        Objects.requireNonNull(handler, "handler");
        Objects.requireNonNull(profil, "profil");
        String nom = profil.nomUtilisateur();
        ClientHandler ancien;
        synchronized (verrouSessions) {
            ancien = clientsConnectes.put(nom, handler);
            if (ancien != null) {
                Session ancienneSession = ancien.detacherSession();
                if (ancienneSession != null) {
                    sessions.fermer(ancienneSession.getId());
                }
            }
            Session session = sessions.creer(nom);
            handler.definirSession(session);
        }
        if (ancien != null && ancien != handler) {
            audio.terminerAppelsDe(nom);
            video.terminerAppelsDe(nom);
            ancien.notifierSessionRemplacee();
        }
        return true;
    }

    public void deconnecterUtilisateur(ClientHandler handler) {
        if (handler == null) {
            return;
        }
        Session session = handler.detacherSession();
        if (session == null) {
            return;
        }
        sessions.fermer(session.getId());
        boolean retire = clientsConnectes.remove(session.getNomUtilisateur(), handler);
        if (retire) {
            audio.terminerAppelsDe(session.getNomUtilisateur());
            video.terminerAppelsDe(session.getNomUtilisateur());
            diffuserListeConnectes();
        }
    }

    public void deconnecterUtilisateur(String nomUtilisateur) {
        final String nom;
        try {
            nom = ValidateurProtocole.normaliserNomUtilisateur(nomUtilisateur);
        } catch (IllegalArgumentException e) {
            return;
        }
        ClientHandler handler = clientsConnectes.get(nom);
        if (handler != null) {
            handler.fermer();
            deconnecterUtilisateur(handler);
        }
    }

    public List<UtilisateurConnecte> listeConnectes() {
        List<UtilisateurConnecte> liste = new ArrayList<>();
        for (ClientHandler handler : clientsConnectes.values()) {
            UtilisateurConnecte utilisateur = handler.getUtilisateur();
            if (utilisateur != null) {
                liste.add(utilisateur.avecPhoto(messagerie.actions().versionPhoto(utilisateur.nomUtilisateur())));
            }
        }
        liste.sort(Comparator.comparing(UtilisateurConnecte::nomUtilisateur));
        return List.copyOf(liste);
    }

    public void diffuserListeConnectes() {
        if (arrete.get()) {
            return;
        }
        Reponse reponse = Reponse.listeConnectes(listeConnectes());
        for (ClientHandler handler : List.copyOf(clientsConnectes.values())) {
            if (handler.estAuthentifie()) {
                handler.envoyerMessage(reponse);
            }
        }
    }

    public DonneesMessage envoyerMessagePrive(String expediteur, String destinataire, String contenu) {
        return envoyer(expediteur, destinataire, contenu, null, Supplement.AUCUN);
    }

    /**
     * Enregistre le message, puis le livre à chaque destinataire connecté.
     *
     * @param conversation nom d'utilisateur du contact, ou identifiant du groupe
     */
    DonneesMessage envoyer(String expediteur, String conversation, String contenu, PieceJointe piece,
                           Supplement supplement) {
        boolean groupe = estGroupe(conversation);
        if (!groupe) {
            enregistrerUtilisateur(expediteur);
            enregistrerUtilisateur(conversation);
            messagerie.conversationPrivee(expediteur, conversation);
        }
        Message m = messagerie.envoyer(expediteur, cleBase(expediteur, conversation), contenu, piece, supplement);
        messagerie.membres(m.getConversationId()).stream().filter(membre -> !membre.equals(expediteur))
                .forEach(this::livrerEnAttente);
        if (groupe) {
            String nom = messagerie.conversation(conversation).map(Conversation::getNom).orElse(conversation);
            notificateur.notifier(Notificateur.Evenement.NOUVEAU_MESSAGE,
                    authentification.nomCompletDe(expediteur).orElse(expediteur), "groupe " + nom, true);
        } else {
            notifier(Notificateur.Evenement.NOUVEAU_MESSAGE, expediteur, conversation);
        }
        return versDonnees(messagerie.apercu(m.getId()).orElseThrow(), expediteur);
    }

    private static boolean estGroupe(String conversation) {
        return conversation.startsWith(Commande.PREFIXE_GROUPE);
    }

    /** Identifiant en base d'une discussion désignée par un contact ou par un groupe. */
    static String cleBase(String moi, String conversation) {
        return estGroupe(conversation) ? conversation : Conversation.idPrivee(moi, conversation);
    }

    /**
     * Envoie dans l'ordre les messages pas encore reçus par cet utilisateur, et prévient leurs expéditeurs.
     * Appelé à chaque envoi et à chaque connexion ; le verrou évite qu'un message parte deux fois.
     */
    public void livrerEnAttente(String nom) {
        ClientHandler destinataire = clientsConnectes.get(nom);
        if (destinataire == null || !destinataire.estAuthentifie()) {
            return;
        }
        List<Message> livres = new ArrayList<>();
        synchronized (destinataire) {
            for (Message m : messagerie.messagesEnAttente(nom)) {
                if (!destinataire.envoyerMessage(Reponse.messageRecu(versDonnees(m, nom)))) {
                    break;
                }
                messagerie.marquerLivre(m.getId(), nom).ifPresent(livres::add);
            }
        }
        livres.forEach(this::prevenirExpediteur);
    }

    /** Le statut d'un message de groupe est celui du membre le moins avancé : « lu » veut dire lu par tous. */
    private void prevenirExpediteur(Message m) {
        switch (m.getStatut()) {
            case LIVRE -> envoyerAccuseLivraison(m.getExpediteur(), m.getId());
            case LU -> envoyerAccuseLecture(m.getExpediteur(), m.getId());
            default -> { }
        }
    }

    /** Faux si ce message n'existe pas ou n'est pas adressé à ce lecteur. */
    public boolean marquerLu(long idMessage, String lecteur) {
        if (messagerie.statutPour(idMessage, lecteur).isEmpty()) {
            return false;
        }
        messagerie.marquerLu(idMessage, lecteur).ifPresent(this::prevenirExpediteur);
        return true;
    }

    public void marquerConversationLue(String lecteur, String contact) {
        String id = cleBase(lecteur, contact);
        if (messagerie.conversation(id).isEmpty()) {
            return;
        }
        messagerie.marquerConversationLue(id, lecteur).forEach(this::prevenirExpediteur);
        ActionsDao actions = messagerie.actions();
        ActionsDao.Reglages reglages = actions.reglages(id, lecteur);
        if (reglages.nonLue()) {
            actions.regler(id, lecteur, new ActionsDao.Reglages(reglages.archivee(), false));
        }
    }

    /** Faux si le message est inconnu ou n'a pas été écrit par le demandeur. */
    public boolean supprimerPourTous(long idMessage, String demandeur) {
        Optional<Message> supprime = messagerie.supprimerPourTous(idMessage, demandeur);
        supprime.ifPresent(m -> messagerie.membres(m.getConversationId()).stream()
                .filter(membre -> !membre.equals(demandeur))
                .map(clientsConnectes::get)
                .filter(Objects::nonNull)
                .forEach(handler -> handler.envoyerMessage(Reponse.messageSupprime(idMessage))));
        return supprime.isPresent();
    }

    public List<DonneesMessage> historique(String demandeur, String contact, long avantId) {
        String id = cleBase(demandeur, contact);
        if (messagerie.conversation(id).isEmpty()) {
            return List.of();
        }
        return messagerie.historique(id, demandeur, ConstantesProtocole.TAILLE_PAGE_HISTORIQUE, avantId).stream()
                .map(m -> versDonnees(m, demandeur)).toList();
    }

    /** Une discussion à deux dont tout a été supprimé n'est plus proposée ; un groupe reste toujours visible. */
    public List<ResumeConversation> conversationsDe(String nom) {
        return messagerie.conversationsDe(nom).stream().map(c -> resume(c, nom))
                .filter(r -> r.groupe() != null || r.dernier() != null).toList();
    }

    ResumeConversation resume(Conversation c, String lecteur) {
        List<Message> dernier = messagerie.historique(c.getId(), lecteur, 1, 0);
        ActionsDao.Reglages reglages = messagerie.actions().reglages(c.getId(), lecteur);
        UtilisateurConnecte contact = c.estGroupe()
                ? new UtilisateurConnecte(c.getId(), c.getNom(), false, 0L)
                : profil(c.titrePour(lecteur));
        DonneesGroupe groupe = !c.estGroupe() ? null
                : new DonneesGroupe(c.getCreateur(), c.getMembres().stream().map(this::profil).toList());
        return new ResumeConversation(contact, dernier.isEmpty() ? null : versDonnees(dernier.get(0), lecteur),
                messagerie.nombreNonLus(c.getId(), lecteur), reglages.archivee(), reglages.nonLue(), groupe);
    }

    /** Utilisateur connecté ou non, avec la version de sa photo ; sans son numéro de téléphone. */
    UtilisateurConnecte profil(String nom) {
        return new UtilisateurConnecte(nom, authentification.nomCompletDe(nom).orElse(nom),
                clientsConnectes.containsKey(nom), 0L).avecPhoto(messagerie.actions().versionPhoto(nom));
    }

    void envoyerA(String nom, Reponse reponse) {
        ClientHandler handler = clientsConnectes.get(nom);
        if (handler != null && handler.estAuthentifie()) {
            handler.envoyerMessage(reponse);
        }
    }

    /** Envoie le groupe à jour aux autres membres. */
    void diffuserConversation(Conversation c, String auteur) {
        c.getMembres().stream().filter(membre -> !membre.equals(auteur))
                .forEach(membre -> envoyerA(membre, Reponse.conversationModifiee(resume(c, membre))));
    }

    /** Envoie le message à jour aux autres membres et renvoie la version de l'auteur du changement. */
    DonneesMessage diffuserModification(long idMessage, String auteur) {
        Message m = messagerie.apercu(idMessage).orElseThrow();
        messagerie.membres(m.getConversationId()).stream()
                .filter(membre -> !membre.equals(auteur) && messagerie.actions().estVisible(idMessage, membre))
                .forEach(membre -> envoyerA(membre, Reponse.messageModifie(versDonnees(m, membre))));
        return versDonnees(m, auteur);
    }

    public void definirNotificateur(Notificateur notificateur) {
        this.notificateur = Objects.requireNonNull(notificateur, "notificateur");
    }

    private void notifier(Notificateur.Evenement evenement, String expediteur, String destinataire) {
        notificateur.notifier(evenement, authentification.nomCompletDe(expediteur).orElse(expediteur),
                authentification.nomCompletDe(destinataire).orElse(destinataire),
                clientsConnectes.containsKey(destinataire));
    }

    /** La table des utilisateurs du module messagerie suit celle des comptes. */
    void enregistrerUtilisateur(String nom) {
        messagerie.inscrireOuRetrouver(nom, authentification.nomCompletDe(nom).orElse(nom));
    }

    /** @param lecteur l'étoile « important » est propre à chacun */
    DonneesMessage versDonnees(Message m, String lecteur) {
        Conversation c = messagerie.conversation(m.getConversationId()).orElseThrow();
        String destination = c.estGroupe() ? c.getId() : c.titrePour(m.getExpediteur());
        if (m.estSupprime()) {
            return new DonneesMessage(m.getId(), m.getExpediteur(), destination, "", m.getDateEnvoi().toEpochMilli(),
                    DonneesMessage.STATUT_SUPPRIME, DonneesMessage.TYPE_TEXTE);
        }
        ActionsDao actions = messagerie.actions();
        Supplement s = actions.supplement(m.getId());
        Optional<Message> cite = s.reponseA() == 0 ? Optional.empty() : messagerie.apercu(s.reponseA());
        PieceJointe piece = m.getPieceJointe();
        DetailsMessage details = new DetailsMessage(
                piece == null ? null : new DonneesPiece(piece.getNomFichier(), piece.getTypeMime(), piece.getTaille()),
                s.reponseA(), cite.map(Message::getExpediteur).orElse(""), cite.map(Serveur::extrait).orElse(""),
                s.contact(), s.transfere(), s.epingle(), actions.estEtoile(m.getId(), lecteur),
                actions.reactions(m.getId()).entrySet().stream()
                        .map(r -> new DetailsMessage.Reaction(r.getKey(), r.getValue())).toList());
        return new DonneesMessage(m.getId(), m.getExpediteur(), destination, m.getContenu(),
                m.getDateEnvoi().toEpochMilli(), m.getStatut().name(),
                s.contact().isEmpty() ? DonneesMessage.TYPE_TEXTE : DonneesMessage.TYPE_CONTACT, details);
    }

    private static String extrait(Message m) {
        if (m.estSupprime()) {
            return "Message supprimé";
        }
        String texte = !m.getContenu().isEmpty() || !m.aPieceJointe() ? m.getContenu() : m.getPieceJointe().getNomFichier();
        return texte.length() <= LONGUEUR_EXTRAIT ? texte : texte.substring(0, LONGUEUR_EXTRAIT) + "…";
    }

    public ServiceMessagerie getMessagerie() {
        return messagerie;
    }

    public boolean transmettreSignal(DonneesSignalAppel signal) {
        if (signal == null) {
            return false;
        }
        if (signal.type() == TypeSignalAppel.INVITATION && authentification.existe(signal.destinataire())) {
            notifier(Notificateur.Evenement.APPEL_ENTRANT, signal.appelant(), signal.destinataire());
        }
        ClientHandler destinataire = clientsConnectes.get(signal.destinataire());
        if (destinataire == null || !destinataire.estAuthentifie()) {
            return false;
        }
        return destinataire.envoyerMessage(Reponse.signalAppel(signal));
    }

    public boolean envoyerAccuseLivraison(String destinataire, long idMessage) {
        ClientHandler handler = clientsConnectes.get(destinataire);
        return handler != null && handler.envoyerMessage(Reponse.accuseLivraison(idMessage));
    }

    public boolean envoyerAccuseLecture(String destinataire, long idMessage) {
        ClientHandler handler = clientsConnectes.get(destinataire);
        return handler != null && handler.envoyerMessage(Reponse.accuseLecture(idMessage));
    }

    public int getPort() {
        SSLServerSocket socket = serverSocket;
        return socket == null ? configuration.port() : socket.getLocalPort();
    }

    public boolean estDemarre() {
        return demarre.get() && !arrete.get();
    }

    public int getNombreConnexionsActives() {
        return handlersActifs.size();
    }

    public int getNombreClientsConnectes() {
        return clientsConnectes.size();
    }

    public Map<String, ClientHandler> getClientsConnectes() {
        return Map.copyOf(clientsConnectes);
    }

    public ConfigurationServeur getConfiguration() {
        return configuration;
    }

    public GestionnaireAuthentification getAuthentification() {
        return authentification;
    }

    public GestionnaireSessions getSessions() {
        return sessions;
    }

    public ServeurAudio getAudio() {
        return audio;
    }

    public ServeurVideo getVideo() {
        return video;
    }

    public ServiceSms getServiceSms() {
        return serviceSms;
    }

    public GestionnaireCodesSms getCodesSms() {
        return codesSms;
    }

    public void attendreArret() throws InterruptedException {
        latchArret.await();
    }

    public void arreter() {
        if (!arrete.compareAndSet(false, true)) {
            return;
        }
        demarre.set(false);
        fermerSilencieusement(serverSocket);
        audio.arreter();
        video.arreter();
        for (ClientHandler handler : List.copyOf(handlersActifs)) {
            handler.fermer();
            deconnecterUtilisateur(handler);
        }
        executeur.shutdownNow();
        try {
            executeur.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        handlersActifs.clear();
        clientsConnectes.clear();
        for (Session session : sessions.sessionsActives()) {
            sessions.fermer(session.getId());
        }
        latchArret.countDown();
        LOG.info("Serveur arrete");
    }

    @Override
    public void close() {
        arreter();
    }

    private static ThreadFactory fabriqueThreads() {
        AtomicInteger compteur = new AtomicInteger();
        return tache -> {
            Thread thread = new Thread(tache, "serveur-client-" + compteur.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

    private static void fermerSilencieusement(Closeable ressource) {
        if (ressource == null) {
            return;
        }
        try {
            ressource.close();
        } catch (IOException ignored) {
        }
    }
}
