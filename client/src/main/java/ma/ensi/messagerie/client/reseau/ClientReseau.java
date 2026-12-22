package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.FiltreDeserialisation;
import ma.ensi.messagerie.commun.protocole.Reponse;
import ma.ensi.messagerie.commun.protocole.Requete;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class ClientReseau implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ClientReseau.class);

    private final SSLContext contexteTls;
    private final int delaiConnexionMs;
    private final int delaiLectureMs;
    private final ReentrantLock verrouEcriture = new ReentrantLock();
    private final AtomicBoolean connecte = new AtomicBoolean(false);
    private final AtomicBoolean ecouteLancee = new AtomicBoolean(false);
    private final AtomicBoolean fermetureVolontaire = new AtomicBoolean(false);

    private volatile SSLSocket socket;
    private volatile String adresseIP = "";
    private volatile int port;
    private volatile ObjectOutputStream sortie;
    private volatile ObjectInputStream entree;
    private volatile Thread threadEcoute;
    private volatile Consumer<Reponse> ecouteurReponse = reponse -> {
    };
    private volatile BiConsumer<ClientReseau, Throwable> ecouteurDeconnexion = (reseau, cause) -> {
    };

    public ClientReseau() {
        this(TlsSupport.contexteClientParDefaut(), ConstantesProtocole.DELAI_CONNEXION_MS,
                ConstantesProtocole.DELAI_LECTURE_MS);
    }

    public ClientReseau(SSLContext contexteTls) {
        this(contexteTls, ConstantesProtocole.DELAI_CONNEXION_MS, ConstantesProtocole.DELAI_LECTURE_MS);
    }

    public ClientReseau(SSLContext contexteTls, int delaiConnexionMs, int delaiLectureMs) {
        this.contexteTls = Objects.requireNonNull(contexteTls, "contexteTls");
        if (delaiConnexionMs <= 0 || delaiLectureMs <= 0) {
            throw new IllegalArgumentException("Les delais doivent etre strictement positifs");
        }
        this.delaiConnexionMs = delaiConnexionMs;
        this.delaiLectureMs = delaiLectureMs;
    }

    public void connecterAuServeur(String ip, int port) throws IOException {
        ValidateurProtocole.validerAdresse(ip);
        ValidateurProtocole.validerPort(port);
        if (connecte.get()) {
            throw new IllegalStateException("Le client est deja connecte");
        }
        this.adresseIP = ip.trim();
        this.port = port;
        SSLSocket nouvelle = (SSLSocket) contexteTls.getSocketFactory().createSocket();
        boolean succes = false;
        try {
            nouvelle.setTcpNoDelay(true);
            nouvelle.setSoTimeout(delaiConnexionMs);
            nouvelle.setEnabledProtocols(TlsSupport.protocolesAutorises(nouvelle.getSupportedProtocols()));
            SSLParameters parametres = nouvelle.getSSLParameters();
            parametres.setEndpointIdentificationAlgorithm("HTTPS");
            nouvelle.setSSLParameters(parametres);
            nouvelle.connect(new InetSocketAddress(this.adresseIP, port), delaiConnexionMs);
            nouvelle.startHandshake();

            ObjectOutputStream fluxSortie = new ObjectOutputStream(nouvelle.getOutputStream());
            fluxSortie.flush();
            ObjectInputStream fluxEntree = new ObjectInputStream(nouvelle.getInputStream());
            fluxEntree.setObjectInputFilter(FiltreDeserialisation.creer(() -> true));
            nouvelle.setSoTimeout(delaiLectureMs);

            socket = nouvelle;
            sortie = fluxSortie;
            entree = fluxEntree;
            fermetureVolontaire.set(false);
            connecte.set(true);
            succes = true;
        } finally {
            if (!succes) {
                fermerSocket(nouvelle);
            }
        }
    }

    public void envoyerMessage(Requete requete) throws IOException {
        Objects.requireNonNull(requete, "requete");
        IOException erreur = null;
        verrouEcriture.lock();
        try {
            ObjectOutputStream flux = sortie;
            if (!connecte.get() || flux == null) {
                throw new IOException("Client non connecte");
            }
            flux.reset();
            flux.writeObject(requete);
            flux.flush();
        } catch (IOException e) {
            erreur = e;
        } finally {
            verrouEcriture.unlock();
        }
        if (erreur != null) {
            signalerPerte(erreur);
            throw erreur;
        }
    }

    public void ecouterServeur() {
        if (!connecte.get()) {
            throw new IllegalStateException("Le client n'est pas connecte");
        }
        if (!ecouteLancee.compareAndSet(false, true)) {
            throw new IllegalStateException("L'ecoute du serveur est deja demarree");
        }
        Thread thread = new Thread(this::boucleEcoute, "client-reseau-ecoute-" + port);
        thread.setDaemon(true);
        threadEcoute = thread;
        thread.start();
    }

    private void boucleEcoute() {
        Throwable perte = null;
        try {
            while (connecte.get()) {
                Object objet = entree.readObject();
                if (!(objet instanceof Reponse reponse)) {
                    perte = new IOException("Trame inattendue recue du serveur");
                    break;
                }
                try {
                    ecouteurReponse.accept(reponse);
                } catch (RuntimeException e) {
                    LOG.warn("Erreur dans l'ecouteur de reponse : {}", e.getMessage());
                }
            }
        } catch (EOFException | SocketException e) {
            if (connecte.get() && !fermetureVolontaire.get()) {
                perte = e;
            }
        } catch (SocketTimeoutException e) {
            if (connecte.get() && !fermetureVolontaire.get()) {
                perte = e;
            }
        } catch (IOException | ClassNotFoundException e) {
            if (connecte.get() && !fermetureVolontaire.get()) {
                perte = e;
            }
        } finally {
            ecouteLancee.set(false);
            if (perte != null) {
                signalerPerte(perte);
            }
        }
    }

    private void signalerPerte(Throwable cause) {
        if (connecte.compareAndSet(true, false)) {
            fermerSocket(socket);
            try {
                ecouteurDeconnexion.accept(this, cause);
            } catch (RuntimeException e) {
                LOG.warn("Erreur dans l'ecouteur de deconnexion : {}", e.getMessage());
            }
        }
    }

    public void deconnecter() {
        fermetureVolontaire.set(true);
        connecte.set(false);
        fermerSocket(socket);
    }

    public boolean estConnecte() {
        return connecte.get();
    }

    public String getAdresseIP() {
        return adresseIP;
    }

    public int getPort() {
        return port;
    }

    public Socket getSocket() {
        return socket;
    }

    public Thread getThreadEcoute() {
        return threadEcoute;
    }

    public void setEcouteurReponse(Consumer<Reponse> ecouteurReponse) {
        this.ecouteurReponse = ecouteurReponse == null ? reponse -> {
        } : ecouteurReponse;
    }

    public void setEcouteurDeconnexion(BiConsumer<ClientReseau, Throwable> ecouteurDeconnexion) {
        this.ecouteurDeconnexion = ecouteurDeconnexion == null ? (reseau, cause) -> {
        } : ecouteurDeconnexion;
    }

    @Override
    public void close() {
        deconnecter();
    }

    private static void fermerSocket(SSLSocket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
