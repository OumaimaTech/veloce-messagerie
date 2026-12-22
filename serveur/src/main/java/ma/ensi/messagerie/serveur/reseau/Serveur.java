package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.messagerie.service.ServiceMessagerie;
import ma.ensi.messagerie.messagerie.persistance.ConnectionBDD;
import ma.ensi.messagerie.serveur.video.ServeurVideo;
import ma.ensi.messagerie.commun.protocole.DonneesMessage;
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
import java.util.concurrent.ConcurrentLinkedQueue;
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
    private static final int MAX_MESSAGES_RECENTS = 10_000;

    private final ConfigurationServeur configuration;
    private final GestionnaireAuthentification authentification;
    private final GestionnaireSessions sessions;
    private final ServiceSms serviceSms;
    private final GestionnaireCodesSms codesSms;
    private final ServeurAudio audio;
    private final ServeurVideo video = new ServeurVideo(Integer.getInteger("veloce.portVideo", 0));

    public ServeurVideo getVideo() { return video; }
    private final SSLContext contexteTls;
    private final Map<String, ClientHandler> clientsConnectes = new ConcurrentHashMap<>();
    private final Set<ClientHandler> handlersActifs = ConcurrentHashMap.newKeySet();
    private final Semaphore placesDisponibles;
    private final ExecutorService executeur;
    private final ConnectionBDD baseMessages;
    final ServiceMessagerie messagerie;
    private final ConcurrentHashMap<Long, DonneesMessage> messagesRecents = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Long> ordreMessagesRecents = new ConcurrentLinkedQueue<>();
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
        this(contexteTls, configuration, authentification, serviceSms, codesSms, ConnectionBDD.enMemoire());
    }

    public Serveur(SSLContext contexteTls, ConfigurationServeur configuration,
                   GestionnaireAuthentification authentification, ServiceSms serviceSms,
                   GestionnaireCodesSms codesSms, ConnectionBDD baseMessages) {
        this.baseMessages = baseMessages;
        this.messagerie = new ServiceMessagerie(baseMessages);
        this.contexteTls = Objects.requireNonNull(contexteTls, "contexteTls");
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.authentification = Objects.requireNonNull(authentification, "authentification");
        this.serviceSms = Objects.requireNonNull(serviceSms, "serviceSms");
        this.codesSms = Objects.requireNonNull(codesSms, "codesSms");
        this.sessions = new GestionnaireSessions();
        this.audio = new ServeurAudio(configuration.portAudio());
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
                liste.add(utilisateur);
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

    public boolean transmettreMessage(DonneesMessage message) {
        if (message == null) {
            return false;
        }
        ClientHandler destinataire = clientsConnectes.get(message.destinataire());
        if (destinataire == null || !destinataire.estAuthentifie()) {
            return false;
        }
        boolean envoye = destinataire.envoyerMessage(Reponse.messageRecu(message));
        if (envoye) {
            enregistrerMessageRecent(message);
        }
        return envoye;
    }

    public boolean transmettreSignal(DonneesSignalAppel signal) {
        if (signal == null) {
            return false;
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

    private void enregistrerMessageRecent(DonneesMessage message) {
        if (messagesRecents.putIfAbsent(message.id(), message) != null) {
            return;
        }
        ordreMessagesRecents.add(message.id());
        while (messagesRecents.size() > MAX_MESSAGES_RECENTS) {
            Long ancien = ordreMessagesRecents.poll();
            if (ancien == null) {
                break;
            }
            messagesRecents.remove(ancien);
        }
    }

    public Optional<DonneesMessage> trouverMessage(long idMessage) {
        return Optional.ofNullable(messagesRecents.get(idMessage));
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
        baseMessages.close();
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
