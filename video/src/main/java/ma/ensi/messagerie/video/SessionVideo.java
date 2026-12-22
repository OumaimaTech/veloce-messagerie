package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.protocole.ValidateurProtocole;
import ma.ensi.messagerie.commun.video.CodecPaquetVideo;
import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import ma.ensi.messagerie.commun.video.PaquetVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.IOException;
import ma.ensi.messagerie.commun.video.FluxVideoTcp;
import java.net.Socket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * Le flux video d'un appel, des deux cotes, a travers le relais TCP du serveur.
 * <ul>
 *     <li>thread {@code video-emission} : 15 images/s, capture -> apercu local -> JPEG -> fragments -> chiffrement
 *     -> relais ; camera coupee : webcam liberee et un paquet de maintien par seconde. Si l'utilisateur refuse la
 *     camera ou si la webcam ne s'ouvre pas, la camera est coupee ({@link #estCameraCoupee()}) ;</li>
 *     <li>thread {@code video-reception} : relais -> dechiffrement -> reassemblage -> JPEG -> image distante.</li>
 * </ul>
 * Les deux consommateurs d'images sont appeles depuis ces threads : l'interface doit repasser sur le thread
 * JavaFX elle-meme (RelaisEvenements). Se cree avec {@link FabriqueSessionVideo}.
 */
public final class SessionVideo implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(SessionVideo.class);
    private static final long PERIODE_NS = TimeUnit.SECONDS.toNanos(1) / ConfigurationVideo.IMAGES_PAR_SECONDE;
    private static final long PAUSE_NS = TimeUnit.MILLISECONDS.toNanos(50);
    private static final long DELAI_NOUVEL_ESSAI_CAMERA_MS = 2_000L;
    private static final int ERREURS_LECTURE_MAX = 15;
    private static final long ATTENTE_FIN_EMISSION_MS = 2_000L;
    private static final long ATTENTE_FIN_RECEPTION_MS = 1_000L;

    private final String hote;
    private final int port;
    private final String jeton;
    private final String appelId;
    private final String utilisateur;
    private final String destinataire;
    private final OuvreurSource ouvreur;
    private final Consumer<BufferedImage> imageDistante;
    private final Consumer<BufferedImage> imageLocale;
    private final Fragmenteur fragmenteur;
    private final Reassembleur reassembleur = new Reassembleur();
    private final AtomicBoolean actif = new AtomicBoolean(false);
    private final AtomicLong imagesEnvoyees = new AtomicLong();
    private final AtomicLong imagesRecues = new AtomicLong();

    private volatile boolean cameraCoupee;
    private volatile long retardDerniereImageMs = -1L;
    private volatile FluxVideoTcp socket;
    private volatile Thread threadEmission;
    private volatile Thread threadReception;
    /** Utilise par le seul thread d'emission. */
    private int numeroImage;

    SessionVideo(String hote, int port, String jeton, String appelId, String utilisateur, String destinataire,
                 OuvreurSource ouvreur, Consumer<BufferedImage> imageDistante, Consumer<BufferedImage> imageLocale) {
        ValidateurProtocole.validerAdresse(hote);
        ValidateurProtocole.validerPort(port);
        ValidateurProtocole.validerIdentifiantAppel(appelId);
        String utilisateurNormalise = ValidateurProtocole.normaliserNomUtilisateur(utilisateur);
        ValidateurProtocole.validerNomUtilisateur(utilisateurNormalise);
        String destinataireNormalise = ValidateurProtocole.normaliserNomUtilisateur(destinataire);
        ValidateurProtocole.validerNomUtilisateur(destinataireNormalise);
        if (utilisateurNormalise.equals(destinataireNormalise)) {
            throw new IllegalArgumentException("On ne s'appelle pas soi-meme en video");
        }
        if (jeton == null || jeton.isBlank() || jeton.length() > 128) {
            throw new IllegalArgumentException("Jeton video invalide");
        }
        this.hote = hote.trim();
        this.port = port;
        this.jeton = jeton;
        this.appelId = appelId;
        this.utilisateur = utilisateurNormalise;
        this.destinataire = destinataireNormalise;
        this.ouvreur = Objects.requireNonNull(ouvreur, "ouvreur");
        this.imageDistante = imageDistante != null ? imageDistante : image -> { };
        this.imageLocale = imageLocale != null ? imageLocale : image -> { };
        this.fragmenteur = new Fragmenteur(appelId, utilisateurNormalise, jeton);
    }

    /** Ouvre la socket vers le relais et lance les deux threads. */
    void demarrer() throws IOException {
        if (!actif.compareAndSet(false, true)) {
            throw new IllegalStateException("La session video est deja demarree");
        }
        Socket nouvelle = new Socket();
        try {
            nouvelle.connect(new InetSocketAddress(InetAddress.getByName(hote), port), 5000);
            socket = new FluxVideoTcp(nouvelle);
        } catch (IOException | RuntimeException e) {
            actif.set(false);
            nouvelle.close();
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException("Initialisation video impossible", e);
        }
        Thread emission = new Thread(this::boucleEmission, "video-emission-" + appelId);
        emission.setDaemon(true);
        Thread reception = new Thread(this::boucleReception, "video-reception-" + appelId);
        reception.setDaemon(true);
        threadEmission = emission;
        threadReception = reception;
        reception.start();
        emission.start();
    }

    // ---- Emission ----

    private void boucleEmission() {
        SourceVideo source = null;
        long prochaineImage = System.nanoTime();
        long prochainEssaiCamera = 0L;
        int erreursLecture = 0;
        // Premier maintien tout de suite : le relais connait notre adresse avant la premiere image.
        long dernierEnvoi = envoyerMaintien();
        try {
            while (actif.get()) {
                if (cameraCoupee) {
                    source = fermer(source);
                    dernierEnvoi = maintenirSiBesoin(dernierEnvoi);
                    LockSupport.parkNanos(PAUSE_NS);
                    continue;
                }
                if (source == null) {
                    if (System.currentTimeMillis() < prochainEssaiCamera) {
                        dernierEnvoi = maintenirSiBesoin(dernierEnvoi);
                        LockSupport.parkNanos(PAUSE_NS);
                        continue;
                    }
                    try {
                        source = ouvreur.ouvrir(utilisateur, () -> actif.get() && !cameraCoupee);
                        erreursLecture = 0;
                        prochaineImage = System.nanoTime();
                    } catch (CameraRefuseeException e) {
                        LOG.info("Camera refusee par l'utilisateur : camera coupee");
                        cameraCoupee = true;
                    } catch (IOException | RuntimeException e) {
                        // Comme une vraie application : camera coupee, l'utilisateur la reactive pour reessayer.
                        if (actif.get() && !cameraCoupee) {
                            LOG.warn("Camera indisponible, camera coupee : {}", e.getMessage());
                        }
                        cameraCoupee = true;
                    }
                    continue;
                }
                long attente = prochaineImage - System.nanoTime();
                if (attente > 0) {
                    LockSupport.parkNanos(attente);
                    continue;
                }
                prochaineImage = Math.max(prochaineImage + PERIODE_NS, System.nanoTime());

                BufferedImage image;
                try {
                    image = source.lireImage();
                    erreursLecture = 0;
                } catch (IOException | RuntimeException e) {
                    LOG.debug("Lecture camera impossible : {}", e.getMessage());
                    if (++erreursLecture >= ERREURS_LECTURE_MAX) {
                        LOG.warn("Camera perdue, nouvel essai dans {} ms", DELAI_NOUVEL_ESSAI_CAMERA_MS);
                        source = fermer(source);
                        prochainEssaiCamera = System.currentTimeMillis() + DELAI_NOUVEL_ESSAI_CAMERA_MS;
                    }
                    dernierEnvoi = maintenirSiBesoin(dernierEnvoi);
                    continue;
                }
                if (!actif.get() || cameraCoupee) {
                    continue;
                }
                if (image.getWidth() != ConfigurationVideo.LARGEUR || image.getHeight() != ConfigurationVideo.HAUTEUR) {
                    image = CodecImage.ajuster(image, ConfigurationVideo.LARGEUR, ConfigurationVideo.HAUTEUR);
                }
                notifier(imageLocale, image);
                if (envoyerImage(image)) {
                    imagesEnvoyees.incrementAndGet();
                    dernierEnvoi = System.currentTimeMillis();
                }
            }
        } finally {
            fermer(source);
        }
    }

    private boolean envoyerImage(BufferedImage image) {
        byte[] jpeg;
        try {
            jpeg = CodecImage.encoder(image, ConfigurationVideo.QUALITE_JPEG);
            if (jpeg.length > fragmenteur.tailleMaxImage()) {
                jpeg = CodecImage.encoder(image, ConfigurationVideo.QUALITE_JPEG_REDUITE);
            }
        } catch (IOException | RuntimeException e) {
            LOG.debug("Compression JPEG impossible : {}", e.getMessage());
            return false;
        }
        if (jpeg.length > fragmenteur.tailleMaxImage()) {
            LOG.debug("Image trop lourde ({} octets), sautee", jpeg.length);
            return false;
        }
        int numero = numeroImage;
        numeroImage = numero == Integer.MAX_VALUE ? 0 : numero + 1;
        long horodatage = System.currentTimeMillis();
        for (PaquetVideo fragment : fragmenteur.fragmenter(numero, horodatage, jpeg)) {
            if (!envoyer(CodecPaquetVideo.encoder(fragment))) {
                return false;
            }
        }
        return true;
    }

    private long maintenirSiBesoin(long dernierEnvoi) {
        if (System.currentTimeMillis() - dernierEnvoi >= ConfigurationVideo.INTERVALLE_MAINTIEN_MS) {
            return envoyerMaintien();
        }
        return dernierEnvoi;
    }

    private long envoyerMaintien() {
        long maintenant = System.currentTimeMillis();
        envoyer(CodecPaquetVideo.encoder(PaquetVideo.maintien(appelId, utilisateur, jeton, numeroImage, maintenant)));
        return maintenant;
    }

    private boolean envoyer(byte[] octets) {
        FluxVideoTcp courante = socket;
        if (courante == null) {
            return false;
        }
        try {
            courante.envoyer(octets);
            return true;
        } catch (IOException e) {
            if (actif.get()) {
                LOG.debug("Envoi video impossible : {}", e.getMessage());
            }
            return false;
        }
    }

    private static SourceVideo fermer(SourceVideo source) {
        if (source != null) {
            try {
                source.close();
            } catch (RuntimeException e) {
                LOG.debug("Fermeture de la camera : {}", e.getMessage());
            }
        }
        return null;
    }

    // ---- Reception ----

    private void boucleReception() {
        try {
            while (actif.get()) {
                FluxVideoTcp courant = socket;
                if (courant == null) break;
                byte[] paquet = courant.lire();
                traiterPaquet(paquet, 0, paquet.length);
            }
        } catch (IOException e) {
            if (actif.get()) LOG.debug("Fin du flux vidéo : {}", e.getMessage());
        } finally {
            close();
        }
    }

    private void traiterPaquet(byte[] donnees, int offset, int longueur) {
        PaquetVideo paquet;
        try {
            paquet = CodecPaquetVideo.decoder(donnees, offset, longueur);
        } catch (IllegalArgumentException e) {
            return;
        }
        if (paquet.estMaintien() || !appelId.equals(paquet.appelId()) || !destinataire.equals(paquet.expediteur())
                || !jeton.equals(paquet.jeton())) {
            return;
        }
        byte[] jpeg = reassembleur.ajouter(paquet);
        if (jpeg == null) {
            return;
        }
        BufferedImage image;
        try {
            image = CodecImage.decoder(jpeg);
        } catch (IOException e) {
            LOG.debug("Image video illisible : {}", e.getMessage());
            return;
        }
        imagesRecues.incrementAndGet();
        retardDerniereImageMs = System.currentTimeMillis() - paquet.horodatage();
        notifier(imageDistante, image);
    }

    private static void notifier(Consumer<BufferedImage> consommateur, BufferedImage image) {
        try {
            consommateur.accept(image);
        } catch (RuntimeException e) {
            LOG.debug("Affichage d'une image impossible : {}", e.getMessage());
        }
    }

    // ---- API publique ----

    /**
     * Coupe ou reactive la camera. Coupee : la webcam est liberee (son voyant s'eteint) et la session envoie un
     * paquet de maintien chaque seconde. Ne bloque pas : la webcam est ouverte et fermee par le thread d'emission.
     */
    public void couperCamera(boolean coupee) {
        cameraCoupee = coupee;
        Thread emission = threadEmission;
        if (emission != null) {
            LockSupport.unpark(emission);
        }
    }

    /**
     * Vrai si la camera est coupee : par l'utilisateur, ou par la session apres un refus d'autorisation ou une
     * webcam indisponible. L'interface s'en sert pour l'etat du bouton camera.
     */
    public boolean estCameraCoupee() {
        return cameraCoupee;
    }

    /** Vrai entre le demarrage et {@link #close()}. */
    public boolean estActive() {
        return actif.get();
    }

    /** Nombre d'images envoyees au relais depuis le debut. */
    public long imagesEnvoyees() {
        return imagesEnvoyees.get();
    }

    /** Nombre d'images completes recues de l'autre participant. */
    public long imagesRecues() {
        return imagesRecues.get();
    }

    /** Images perdues en route (fragments manquants ou arrives trop tard). */
    public long imagesPerdues() {
        return reassembleur.imagesAbandonnees();
    }

    /**
     * Temps entre la capture de la derniere image recue et son affichage possible, en millisecondes (-1 avant la
     * premiere image). Exact sur une seule machine ; entre deux PC, seulement si leurs horloges sont synchronisees.
     */
    public long retardDerniereImageMs() {
        return retardDerniereImageMs;
    }

    /** Identifiant de l'appel. */
    public String getAppelId() {
        return appelId;
    }

    /** Arrete les deux threads, ferme la socket et libere la webcam. Sans effet si deja fermee. */
    @Override
    public void close() {
        if (!actif.getAndSet(false)) {
            return;
        }
        FluxVideoTcp courante = socket;
        socket = null;
        if (courante != null) {
            courante.close();
        }
        Thread emission = threadEmission;
        if (emission != null) {
            LockSupport.unpark(emission);
        }
        joindre(emission, ATTENTE_FIN_EMISSION_MS);
        joindre(threadReception, ATTENTE_FIN_RECEPTION_MS);
    }

    private static void joindre(Thread thread, long delaiMs) {
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(delaiMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
