package ma.ensi.messagerie.serveur.reseau;

import ma.ensi.messagerie.commun.protocole.CodecPaquetAudio;
import ma.ensi.messagerie.commun.protocole.ConstantesProtocole;
import ma.ensi.messagerie.commun.protocole.EntetePaquetAudio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ServeurAudio implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ServeurAudio.class);

    private final int portDemande;
    private final SecureRandom aleatoire = new SecureRandom();
    private final ConcurrentHashMap<String, AppelAudio> appels = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<CleAudio, ConnexionAudio> connexions = new ConcurrentHashMap<>();
    private final Set<Socket> socketsOuverts = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean demarre = new AtomicBoolean(false);

    private volatile ServerSocket serveurSocket;
    private volatile Thread threadAcceptation;

    public ServeurAudio(int port) {
        if (port < 0 || port > 65_535) {
            throw new IllegalArgumentException("Le port audio doit etre compris entre 0 et 65535");
        }
        this.portDemande = port;
    }

    public void demarrer() {
        if (!demarre.compareAndSet(false, true)) {
            throw new IllegalStateException("Le serveur audio est deja demarre");
        }
        ServerSocket nouvelle = null;
        try {
            nouvelle = new ServerSocket();
            nouvelle.setReuseAddress(true);
            nouvelle.bind(new InetSocketAddress(System.getProperty("veloce.ecoute", "127.0.0.1"), portDemande));
            serveurSocket = nouvelle;
        } catch (IOException e) {
            if (nouvelle != null) {
                try {
                    nouvelle.close();
                } catch (IOException ignored) {
                }
            }
            demarre.set(false);
            throw new IllegalStateException("Impossible de demarrer le serveur audio TCP sur le port " + portDemande, e);
        }
        Thread acceptation = new Thread(this::boucleAcceptation, "serveur-audio-tcp");
        acceptation.setDaemon(true);
        threadAcceptation = acceptation;
        acceptation.start();
        LOG.info("Serveur audio TCP demarre sur le port {}", getPort());
    }

    private void boucleAcceptation() {
        while (demarre.get()) {
            ServerSocket courante = serveurSocket;
            if (courante == null) {
                break;
            }
            try {
                Socket socket = courante.accept();
                socket.setTcpNoDelay(true);
                socketsOuverts.add(socket);
                Thread gestion = new Thread(() -> gererConnexion(socket),
                        "serveur-audio-client-" + socket.getPort());
                gestion.setDaemon(true);
                gestion.start();
            } catch (SocketException e) {
                if (demarre.get()) {
                    LOG.debug("Socket audio interrompue : {}", e.getMessage());
                }
                break;
            } catch (IOException e) {
                if (demarre.get()) {
                    LOG.debug("Erreur d'acceptation audio : {}", e.getMessage());
                }
            } catch (RuntimeException e) {
                LOG.debug("Connexion audio ignoree : {}", e.getMessage());
            }
        }
    }

    private void gererConnexion(Socket socket) {
        ConnexionAudio connexion = null;
        try {
            DataInputStream entree = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream sortie = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            connexion = new ConnexionAudio(socket, sortie);
            while (demarre.get() && !socket.isClosed()) {
                int longueur;
                try {
                    longueur = entree.readInt();
                } catch (EOFException e) {
                    break;
                }
                if (longueur <= 0 || longueur > ConstantesProtocole.TAILLE_MAX_PAQUET_AUDIO) {
                    break;
                }
                byte[] paquet = new byte[longueur];
                entree.readFully(paquet);
                traiterPaquet(paquet, connexion);
            }
        } catch (SocketException e) {
            if (demarre.get()) {
                LOG.debug("Connexion audio fermee : {}", e.getMessage());
            }
        } catch (IOException e) {
            if (demarre.get()) {
                LOG.debug("Erreur de reception audio : {}", e.getMessage());
            }
        } catch (RuntimeException e) {
            LOG.debug("Paquet audio ignore : {}", e.getMessage());
        } finally {
            socketsOuverts.remove(socket);
            if (connexion != null) {
                connexion.fermer();
            } else {
                fermerSilencieusement(socket);
            }
            retirerConnexion(socket);
        }
    }

    void traiterPaquet(byte[] paquet, ConnexionAudio source) {
        if (source == null || paquet == null || paquet.length <= 0
                || paquet.length > ConstantesProtocole.TAILLE_MAX_PAQUET_AUDIO) {
            return;
        }
        EntetePaquetAudio entete;
        try {
            entete = CodecPaquetAudio.lireEntete(paquet);
        } catch (IllegalArgumentException e) {
            return;
        }
        AppelAudio appel = appels.get(entete.appelId());
        if (appel == null || !appel.jeton().equals(entete.jeton())
                || !appel.participants().contains(entete.expediteur())) {
            return;
        }
        CleAudio cleSource = new CleAudio(entete.appelId(), entete.expediteur());
        ConnexionAudio existante = connexions.put(cleSource, source);
        if (existante != null && existante != source) {
            existante.fermer();
        }
        source.associer(cleSource, this);
        for (String participant : appel.participants()) {
            if (!participant.equals(entete.expediteur())) {
                ConnexionAudio destination = connexions.get(new CleAudio(entete.appelId(), participant));
                if (destination != null) {
                    destination.envoyer(paquet);
                }
                break;
            }
        }
    }

    void retirerConnexion(ConnexionAudio connexion) {
        if (connexion == null) {
            return;
        }
        CleAudio cle = connexion.cle();
        if (cle != null) {
            connexions.remove(cle, connexion);
        }
    }

    private void retirerConnexion(Socket socket) {
        for (Map.Entry<CleAudio, ConnexionAudio> entree : connexions.entrySet()) {
            if (entree.getValue().socket() == socket) {
                connexions.remove(entree.getKey(), entree.getValue());
            }
        }
    }

    public String creerOuObtenirAppel(String appelId, String demandeur, String destinataire) {
        if (appelId == null || appelId.isBlank() || demandeur == null || destinataire == null
                || demandeur.isBlank() || destinataire.isBlank() || demandeur.equals(destinataire)) {
            throw new IllegalArgumentException("Participants d'appel audio invalides");
        }
        synchronized (appels) {
            AppelAudio existant = appels.get(appelId);
            if (existant != null) {
                if (existant.participants().contains(demandeur) && existant.participants().contains(destinataire)) {
                    return existant.jeton();
                }
                throw new IllegalArgumentException("Identifiant d'appel deja utilise par un autre appel");
            }
            byte[] octets = new byte[32];
            aleatoire.nextBytes(octets);
            String jeton = HexFormat.of().formatHex(octets);
            appels.put(appelId, new AppelAudio(jeton, Set.of(demandeur, destinataire)));
            return jeton;
        }
    }

    public boolean appelExiste(String appelId) {
        return appelId != null && appels.containsKey(appelId);
    }

    public boolean terminerAppel(String appelId) {
        if (appelId == null) {
            return false;
        }
        AppelAudio retire = appels.remove(appelId);
        if (retire == null) {
            return false;
        }
        fermerConnexionsDe(appelId);
        return true;
    }

    public void terminerAppelsDe(String nomUtilisateur) {
        if (nomUtilisateur == null) {
            return;
        }
        for (Map.Entry<String, AppelAudio> entree : appels.entrySet()) {
            if (entree.getValue().participants().contains(nomUtilisateur)) {
                terminerAppel(entree.getKey());
            }
        }
    }

    private void fermerConnexionsDe(String appelId) {
        for (Map.Entry<CleAudio, ConnexionAudio> entree : connexions.entrySet()) {
            if (entree.getKey().appelId().equals(appelId)) {
                ConnexionAudio connexion = entree.getValue();
                connexions.remove(entree.getKey(), connexion);
                connexion.fermer();
            }
        }
    }

    public int nombreAppelsActifs() {
        return appels.size();
    }

    public int getPort() {
        ServerSocket courante = serveurSocket;
        return courante == null ? portDemande : courante.getLocalPort();
    }

    public boolean estDemarre() {
        return demarre.get();
    }

    public void arreter() {
        if (!demarre.getAndSet(false)) {
            return;
        }
        ServerSocket courante = serveurSocket;
        serveurSocket = null;
        if (courante != null) {
            try {
                courante.close();
            } catch (IOException ignored) {
            }
        }
        for (ConnexionAudio connexion : connexions.values()) {
            connexion.fermer();
        }
        connexions.clear();
        for (Socket socket : Set.copyOf(socketsOuverts)) {
            fermerSilencieusement(socket);
        }
        socketsOuverts.clear();
        Thread acceptation = threadAcceptation;
        threadAcceptation = null;
        if (acceptation != null && acceptation != Thread.currentThread()) {
            try {
                acceptation.join(1_000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        appels.clear();
    }

    @Override
    public void close() {
        arreter();
    }

    private static void fermerSilencieusement(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    private record AppelAudio(String jeton, Set<String> participants) {
    }

    private record CleAudio(String appelId, String expediteur) {
    }

    static final class ConnexionAudio {

        private final Socket socket;
        private final DataOutputStream sortie;
        private final Object verrouEcriture = new Object();
        private final AtomicBoolean fermee = new AtomicBoolean(false);
        private volatile CleAudio cle;
        private volatile ServeurAudio serveur;

        ConnexionAudio(Socket socket, DataOutputStream sortie) {
            this.socket = socket;
            this.sortie = sortie;
        }

        Socket socket() {
            return socket;
        }

        CleAudio cle() {
            return cle;
        }

        void associer(CleAudio nouvelleCle, ServeurAudio proprietaire) {
            this.cle = nouvelleCle;
            this.serveur = proprietaire;
        }

        void envoyer(byte[] paquet) {
            if (fermee.get()) {
                return;
            }
            synchronized (verrouEcriture) {
                if (fermee.get()) {
                    return;
                }
                try {
                    sortie.writeInt(paquet.length);
                    sortie.write(paquet);
                    sortie.flush();
                } catch (IOException e) {
                    LOG.debug("Relais audio impossible : {}", e.getMessage());
                    fermer();
                }
            }
        }

        void fermer() {
            if (!fermee.compareAndSet(false, true)) {
                return;
            }
            fermerSilencieusement(socket);
            ServeurAudio proprietaire = serveur;
            if (proprietaire != null) {
                proprietaire.retirerConnexion(this);
            }
        }
    }
}
