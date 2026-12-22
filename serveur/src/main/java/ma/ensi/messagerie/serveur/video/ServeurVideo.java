package ma.ensi.messagerie.serveur.video;

import ma.ensi.messagerie.commun.video.CodecPaquetVideo;
import ma.ensi.messagerie.commun.video.EntetePaquetVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.InetSocketAddress;
import ma.ensi.messagerie.commun.video.FluxVideoTcp;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Relais video TCP du serveur (port 5002 par defaut). Il ne dechiffre rien : il lit l'en-tete en clair, verifie
 * le jeton et le participant, retient l'adresse de chaque participant et renvoie chaque fragment a tous les autres.
 * Meme API publique que ServeurAudio, plus l'ajout et le retrait de participants (pret pour les reunions).
 */
public final class ServeurVideo implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ServeurVideo.class);
    private final Set<Socket> connexions = ConcurrentHashMap.newKeySet();

    private final int portDemande;
    private final SecureRandom aleatoire = new SecureRandom();
    private final ConcurrentHashMap<String, AppelVideo> appels = new ConcurrentHashMap<>();
    private final AtomicBoolean demarre = new AtomicBoolean(false);

    private volatile ServerSocket socket;
    private volatile Thread threadReception;

    /** @param port port TCP d'ecoute, ou 0 pour un port libre choisi par le systeme */
    public ServeurVideo(int port) {
        if (port < 0 || port > 65_535) {
            throw new IllegalArgumentException("Le port video doit etre compris entre 0 et 65535");
        }
        this.portDemande = port;
    }

    /** Ouvre la socket TCP et lance le thread de relais. */
    public void demarrer() {
        if (!demarre.compareAndSet(false, true)) {
            throw new IllegalStateException("Le serveur video est deja demarre");
        }
        ServerSocket nouvelle = null;
        try {
            nouvelle = new ServerSocket();
            nouvelle.setReuseAddress(true);
            nouvelle.bind(new InetSocketAddress(System.getProperty("veloce.ecoute", "127.0.0.1"), portDemande));
            socket = nouvelle;
        } catch (IOException e) {
            if (nouvelle != null) {
                fermer(nouvelle);
            }
            demarre.set(false);
            throw new IllegalStateException("Impossible de demarrer le serveur video TCP sur le port " + portDemande, e);
        }
        Thread reception = new Thread(this::boucleReception, "serveur-video-tcp");
        reception.setDaemon(true);
        threadReception = reception;
        reception.start();
        LOG.info("Serveur video TCP demarre sur le port {}", getPort());
    }

    private static void fermer(java.io.Closeable flux) {
        try { flux.close(); } catch (IOException ignore) { }
    }

    private void boucleReception() {
        while (demarre.get()) {
            ServerSocket ecoute = socket;
            if (ecoute == null) return;
            try {
                Socket pair = ecoute.accept();
                connexions.add(pair);
                if (!demarre.get() || connexions.size() > 256) {
                    connexions.remove(pair);
                    fermer(pair);
                    continue;
                }
                Thread.ofVirtual().name("video-tcp-" + pair.getPort()).start(() -> lireClient(pair));
            } catch (IOException e) {
                if (demarre.get()) LOG.warn("Connexion vidéo interrompue", e);
            }
        }
    }

    private void lireClient(Socket pair) {
        try (pair; var flux = new FluxVideoTcp(pair)) {
            pair.setSoTimeout(15000);
            try {
                while (demarre.get()) traiterPaquet(flux.lire(), flux);
            } finally {
                appels.values().forEach(appel -> appel.adresses().values().removeIf(f -> f == flux));
            }
        } catch (IOException e) {
            LOG.debug("Fin de connexion vidéo : {}", e.getMessage());
        } finally {
            connexions.remove(pair);
        }
    }

    boolean associe(String id, String nom, int port) {
        AppelVideo appel = appels.get(id);
        FluxVideoTcp flux = appel == null ? null : appel.adresses().get(nom);
        return flux != null && flux.portDistant() == port;
    }

    private void traiterPaquet(byte[] donnees, FluxVideoTcp source) {
        EntetePaquetVideo entete;
        try {
            entete = CodecPaquetVideo.lireEntete(donnees, 0, donnees.length);
        } catch (IllegalArgumentException e) {
            return;
        }
        AppelVideo appel = appels.get(entete.appelId());
        if (appel == null || !appel.jetonValide(entete.jeton())
                || !appel.participants().contains(entete.expediteur())) {
            return;
        }
        appel.adresses().put(entete.expediteur(), source);
        if (entete.estMaintien()) {
            return;
        }
        for (Map.Entry<String, FluxVideoTcp> destination : appel.adresses().entrySet()) {
            if (destination.getKey().equals(entete.expediteur())
                    || !appel.participants().contains(destination.getKey())) {
                continue;
            }
            try {
                destination.getValue().envoyer(donnees);
            } catch (IOException e) {
                if (demarre.get()) {
                    LOG.debug("Relais video impossible : {}", e.getMessage());
                }
            }
        }
    }

    /**
     * Cree le canal video d'un appel entre deux personnes, ou renvoie le jeton existant si les deux en font deja
     * partie.
     *
     * @return le jeton a donner aux participants (jamais journalise)
     */
    public String creerOuObtenirAppel(String appelId, String demandeur, String destinataire) {
        if (appelId == null || appelId.isBlank() || demandeur == null || destinataire == null
                || demandeur.isBlank() || destinataire.isBlank() || demandeur.equals(destinataire)) {
            throw new IllegalArgumentException("Participants d'appel video invalides");
        }
        synchronized (appels) {
            AppelVideo existant = appels.get(appelId);
            if (existant != null) {
                if (existant.participants().contains(demandeur) && existant.participants().contains(destinataire)) {
                    return existant.jeton();
                }
                throw new IllegalArgumentException("Identifiant d'appel deja utilise par un autre appel");
            }
            byte[] octets = new byte[32];
            aleatoire.nextBytes(octets);
            String jeton = HexFormat.of().formatHex(octets);
            AppelVideo appel = new AppelVideo(jeton, ConcurrentHashMap.newKeySet(), new ConcurrentHashMap<>());
            appel.participants().addAll(List.of(demandeur, destinataire));
            appels.put(appelId, appel);
            return jeton;
        }
    }

    /** Ajoute un participant a un appel existant (reunions, V2). Renvoie faux si l'appel n'existe pas. */
    public boolean ajouterParticipant(String appelId, String nom) {
        if (appelId == null || nom == null || nom.isBlank()) {
            return false;
        }
        AppelVideo appel = appels.get(appelId);
        return appel != null && appel.participants().add(nom);
    }

    /** Retire un participant d'un appel ; il ne recoit plus rien. Renvoie faux s'il n'en faisait pas partie. */
    public boolean retirerParticipant(String appelId, String nom) {
        if (appelId == null || nom == null) {
            return false;
        }
        AppelVideo appel = appels.get(appelId);
        if (appel == null || !appel.participants().remove(nom)) {
            return false;
        }
        appel.adresses().remove(nom);
        return true;
    }

    /** Vrai si un canal video existe pour cet appel. */
    public String jetonPour(String id, String moi, String autre) {
        AppelVideo appel = appels.get(id);
        return appel != null && appel.participants().contains(moi) && appel.participants().contains(autre)
                ? appel.jeton() : null;
    }

    public boolean appelExiste(String appelId) {
        return appelId != null && appels.containsKey(appelId);
    }

    /** Ferme le canal video d'un appel : ses paquets ne sont plus relayes. */
    public boolean terminerAppel(String appelId) {
        return appelId != null && appels.remove(appelId) != null;
    }

    /**
     * Retire un utilisateur de tous ses appels (deconnexion). Un appel a deux est termine ; une reunion continue
     * sans lui tant qu'il reste au moins deux participants.
     */
    public void terminerAppelsDe(String nomUtilisateur) {
        if (nomUtilisateur == null) {
            return;
        }
        for (Map.Entry<String, AppelVideo> entree : appels.entrySet()) {
            AppelVideo appel = entree.getValue();
            if (!appel.participants().contains(nomUtilisateur)) {
                continue;
            }
            if (appel.participants().size() <= 2) {
                appels.remove(entree.getKey(), appel);
            } else {
                appel.participants().remove(nomUtilisateur);
                appel.adresses().remove(nomUtilisateur);
            }
        }
    }

    /** Nombre de canaux video ouverts. */
    public int nombreAppelsActifs() {
        return appels.size();
    }

    /** Port TCP reellement utilise (utile quand on a demande le port 0). */
    public int getPort() {
        ServerSocket courante = socket;
        return courante == null ? portDemande : courante.getLocalPort();
    }

    /** Vrai entre {@link #demarrer()} et {@link #arreter()}. */
    public boolean estDemarre() {
        return demarre.get();
    }

    /** Ferme la socket, arrete le thread et oublie tous les appels. Sans effet si deja arrete. */
    public void arreter() {
        if (!demarre.getAndSet(false)) {
            return;
        }
        ServerSocket courante = socket;
        socket = null;
        if (courante != null) {
            fermer(courante);
        }
        Thread reception = threadReception;
        threadReception = null;
        if (reception != null && reception != Thread.currentThread()) {
            try {
                reception.join(1_000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        connexions.forEach(ServeurVideo::fermer);
        appels.clear();
        LOG.info("Serveur video arrete");
    }

    @Override
    public void close() {
        arreter();
    }

    private record AppelVideo(String jeton, Set<String> participants, Map<String, FluxVideoTcp> adresses) {

        boolean jetonValide(String propose) {
            return MessageDigest.isEqual(jeton.getBytes(StandardCharsets.UTF_8),
                    propose.getBytes(StandardCharsets.UTF_8));
        }
    }
}
