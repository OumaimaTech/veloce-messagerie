package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.media.CanalMedia;
import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import ma.ensi.messagerie.serveur.video.ServeurVideo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import ma.ensi.messagerie.commun.video.FluxVideoTcp;
import java.net.ServerSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sessions de bout en bout avec le vrai relais sur la boucle locale, sans webcam (plan 6.5, etape 5). */
class SessionVideoTest {

    private static final String APPEL = "appel-video-test";
    private static final String HOTE = "127.0.0.1";

    private final List<AutoCloseable> aFermer = new ArrayList<>();
    private ServeurVideo relais;
    private String jeton;

    @BeforeEach
    void demarrerRelais() {
        relais = new ServeurVideo(0);
        relais.demarrer();
        jeton = relais.creerOuObtenirAppel(APPEL, "alice", "bob");
    }

    @AfterEach
    void toutFermer() throws Exception {
        for (AutoCloseable ressource : aFermer) {
            ressource.close();
        }
        relais.arreter();
    }

    private SessionVideo session(String moi, String autre, int port, OuvreurSource ouvreur,
                                 java.util.function.Consumer<BufferedImage> distante,
                                 java.util.function.Consumer<BufferedImage> locale) throws IOException {
        SessionVideo session = new SessionVideo(HOTE, port, jeton, APPEL, moi, autre, ouvreur, distante, locale);
        session.demarrer();
        aFermer.add(0, session);
        return session;
    }

    private SessionVideo session(String moi, String autre, OuvreurSource ouvreur) throws IOException {
        return session(moi, autre, relais.getPort(), ouvreur, null, null);
    }

    private static boolean attendre(BooleanSupplier condition, long delaiMs) throws InterruptedException {
        long fin = System.currentTimeMillis() + delaiMs;
        while (System.currentTimeMillis() < fin) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(20);
        }
        return condition.getAsBoolean();
    }

    @Test
    void deuxSessionsSEchangentDesImagesAuMoinsA10ImagesParSeconde() throws Exception {
        AtomicReference<BufferedImage> derniereRecueParBob = new AtomicReference<>();
        AtomicInteger apercusAlice = new AtomicInteger();
        SessionVideo alice = FabriqueSessionVideo.factice().demarrer(
                new CanalMedia(HOTE, relais.getPort(), jeton, APPEL, "alice", "bob"),
                null, image -> apercusAlice.incrementAndGet());
        aFermer.add(alice);
        SessionVideo bob = FabriqueSessionVideo.factice().demarrer(
                new CanalMedia(HOTE, relais.getPort(), jeton, APPEL, "bob", "alice"),
                derniereRecueParBob::set, null);
        aFermer.add(bob);

        assertTrue(attendre(() -> alice.imagesRecues() >= 5 && bob.imagesRecues() >= 5, 5_000),
                "images recues : alice=" + alice.imagesRecues() + ", bob=" + bob.imagesRecues());

        long avant = bob.imagesRecues();
        Thread.sleep(2_000);
        double cadence = (bob.imagesRecues() - avant) / 2.0;

        assertTrue(cadence >= 10.0, "cadence mesuree : " + cadence + " images/s");
        long retard = bob.retardDerniereImageMs();
        assertTrue(retard >= 0 && retard < 300, "retard mesure : " + retard + " ms (plan : moins de 300 ms)");
        assertTrue(apercusAlice.get() >= 10, "l'apercu local recoit aussi les images");
        BufferedImage image = derniereRecueParBob.get();
        assertNotNull(image);
        assertEquals(ConfigurationVideo.LARGEUR, image.getWidth());
        assertEquals(ConfigurationVideo.HAUTEUR, image.getHeight());
        assertTrue(alice.estActive() && bob.estActive());
    }

    @Test
    void cameraCoupeeLibereLaWebcamPuisRepartQuandOnLaReactive() throws Exception {
        SourceComptee compteur = new SourceComptee();
        SessionVideo alice = session("alice", "bob", compteur);
        SessionVideo bob = session("bob", "alice", OuvreurSource.factice());
        assertTrue(attendre(() -> bob.imagesRecues() >= 5, 5_000));

        alice.couperCamera(true);

        assertTrue(alice.estCameraCoupee());
        assertTrue(attendre(() -> compteur.fermetures.get() == 1, 2_000), "la webcam doit etre liberee");
        Thread.sleep(200);
        long envoyees = alice.imagesEnvoyees();
        long recuesParBob = bob.imagesRecues();
        long recuesParAlice = alice.imagesRecues();
        Thread.sleep(1_500);
        assertEquals(envoyees, alice.imagesEnvoyees(), "plus aucune image envoyee camera coupee");
        assertEquals(recuesParBob, bob.imagesRecues());
        assertTrue(alice.imagesRecues() > recuesParAlice, "Alice continue de voir Bob, camera coupee");

        alice.couperCamera(false);

        assertTrue(attendre(() -> compteur.ouvertures.get() == 2, 2_000), "la webcam est rouverte");
        assertTrue(attendre(() -> bob.imagesRecues() >= recuesParBob + 5, 3_000), "Bob revoit Alice");
    }

    @Test
    void sansCameraLaSessionRecoitQuandMemeGraceAuxMaintiens() throws Exception {
        OuvreurSource sansCamera = (utilisateur, voulue) -> {
            throw new IOException("aucune webcam");
        };
        SessionVideo alice = session("alice", "bob", sansCamera);
        SessionVideo bob = session("bob", "alice", OuvreurSource.factice());

        assertTrue(attendre(() -> alice.imagesRecues() >= 5, 5_000),
                "le relais connait Alice par ses paquets de maintien");
        assertEquals(0, alice.imagesEnvoyees());
        assertEquals(0, bob.imagesRecues());
        assertTrue(alice.estActive());
        assertTrue(alice.estCameraCoupee(), "webcam indisponible : camera coupee, comme dans une vraie appli");
    }

    @Test
    void refusDeLaCameraCoupeLaCameraEtRedemandeALaReactivation() throws Exception {
        SourceComptee webcam = new SourceComptee();
        AutorisationScriptee autorisation = new AutorisationScriptee(false, true);
        SessionVideo alice = session("alice", "bob", OuvreurSource.avecAutorisation(webcam, autorisation));
        SessionVideo bob = session("bob", "alice", OuvreurSource.factice());

        assertTrue(attendre(alice::estCameraCoupee, 2_000), "refus : camera coupee");
        assertTrue(attendre(() -> alice.imagesRecues() >= 5, 5_000), "Alice voit quand meme Bob");
        assertEquals(1, autorisation.demandes.get());
        assertEquals(0, webcam.ouvertures.get(), "webcam jamais ouverte apres un refus");
        assertEquals(0, alice.imagesEnvoyees());
        assertEquals(0, bob.imagesRecues(), "Bob ne recoit rien, pas meme une mire");

        alice.couperCamera(false);

        assertTrue(attendre(() -> webcam.ouvertures.get() == 1, 2_000), "accepte la deuxieme fois : webcam ouverte");
        assertEquals(2, autorisation.demandes.get());
        assertTrue(attendre(() -> bob.imagesRecues() >= 5, 3_000), "Bob voit Alice");
        assertFalse(alice.estCameraCoupee());
    }

    @Test
    void autorisationDemandeeUneSeuleFoisPourToutesLesSessions() throws Exception {
        SourceComptee webcam = new SourceComptee();
        AutorisationScriptee autorisation = new AutorisationScriptee(true);
        OuvreurSource ouvreur = OuvreurSource.avecAutorisation(webcam, autorisation);
        SessionVideo alice = session("alice", "bob", ouvreur);
        SessionVideo bob = session("bob", "alice", OuvreurSource.factice());
        assertTrue(attendre(() -> bob.imagesRecues() >= 3, 5_000));

        alice.couperCamera(true);
        assertTrue(attendre(() -> webcam.fermetures.get() == 1, 2_000));
        alice.couperCamera(false);
        assertTrue(attendre(() -> webcam.ouvertures.get() == 2, 2_000));
        alice.close();
        SessionVideo appelSuivant = session("alice", "bob", ouvreur);
        assertTrue(attendre(() -> webcam.ouvertures.get() == 3, 2_000));

        assertEquals(1, autorisation.demandes.get(), "un oui vaut pour toute l'application");
        assertTrue(appelSuivant.estActive());
    }

    @Test
    void webcamIndisponiblePrevientLUtilisateurEtNEnvoieAucuneMire() throws Exception {
        AtomicInteger essais = new AtomicInteger();
        OuvreurSource webcamEnPanne = (utilisateur, voulue) -> {
            essais.incrementAndGet();
            throw new IOException("Could not read frame in start()");
        };
        AutorisationScriptee autorisation = new AutorisationScriptee(true);
        SessionVideo alice = session("alice", "bob", OuvreurSource.avecAutorisation(webcamEnPanne, autorisation));
        SessionVideo bob = session("bob", "alice", OuvreurSource.factice());

        assertTrue(attendre(alice::estCameraCoupee, 2_000));
        assertTrue(attendre(() -> autorisation.raisons.size() == 1, 2_000), "l'utilisateur est prevenu");
        assertTrue(autorisation.raisons.get(0).startsWith("Impossible d'utiliser la caméra"));
        Thread.sleep(2_500);
        assertEquals(1, essais.get(), "pas de nouvel essai sans que l'utilisateur reactive la camera");
        assertEquals(0, alice.imagesEnvoyees());
        assertEquals(0, bob.imagesRecues(), "aucune mire de couleurs envoyee a la place");

        alice.couperCamera(false);

        assertTrue(attendre(() -> autorisation.raisons.size() == 2, 2_000), "reactivee : nouvel essai, nouvel avis");
        assertEquals(2, essais.get());
        assertTrue(attendre(alice::estCameraCoupee, 2_000));
    }

    @Test
    void appelTermineFenetreOuverteLaWebcamNeSAllumePas() throws Exception {
        SourceComptee webcam = new SourceComptee();
        java.util.concurrent.CountDownLatch fenetreOuverte = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch reponse = new java.util.concurrent.CountDownLatch(1);
        AutorisationCamera lente = () -> {
            fenetreOuverte.countDown();
            try {
                reponse.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return true;
        };
        SessionVideo alice = session("alice", "bob", OuvreurSource.avecAutorisation(webcam, lente));
        assertTrue(fenetreOuverte.await(2, java.util.concurrent.TimeUnit.SECONDS));

        Thread fermeture = new Thread(alice::close);
        fermeture.start();
        assertTrue(attendre(() -> !alice.estActive(), 1_000));
        reponse.countDown();
        fermeture.join(3_000);

        Thread.sleep(300);
        assertEquals(0, webcam.ouvertures.get(), "l'appel est fini : la webcam ne doit pas s'allumer");
    }

    @Test
    void fermetureArreteLesThreadsEtLibereLaCamera() throws Exception {
        SourceComptee compteur = new SourceComptee();
        SessionVideo alice = session("alice", "bob", compteur);
        SessionVideo bob = session("bob", "alice", OuvreurSource.factice());
        assertTrue(attendre(() -> bob.imagesRecues() >= 3, 5_000));

        alice.close();
        alice.close();

        assertFalse(alice.estActive());
        assertTrue(attendre(() -> compteur.fermetures.get() == compteur.ouvertures.get(), 2_000),
                "la webcam est liberee a la fermeture");
        long envoyees = alice.imagesEnvoyees();
        long recues = bob.imagesRecues();
        Thread.sleep(500);
        assertEquals(envoyees, alice.imagesEnvoyees(), "le thread d'emission est arrete");
        assertTrue(bob.imagesRecues() - recues <= 1, "Bob ne recoit plus rien d'Alice");
        assertTrue(bob.estActive());
    }

    @Test
    void imagesArriventMalgre10PourCentDeFragmentsOmis() throws Exception {
        try (ProxyAvecPertes proxy = new ProxyAvecPertes(relais.getPort(), 0.10, 7)) {
            SessionVideo alice = session("alice", "bob", proxy.port(), OuvreurSource.factice(), null, null);
            SessionVideo bob = session("bob", "alice", OuvreurSource.factice());

            assertTrue(attendre(() -> bob.imagesRecues() >= 10, 8_000),
                    "Bob doit recevoir des images malgre les pertes : " + bob.imagesRecues());
            assertTrue(proxy.perdus.get() > 0, "le proxy a bien perdu des paquets");
            assertTrue(alice.estActive() && bob.estActive());
        }
    }

    @Test
    void parametresInvalidesRefuses() {
        OuvreurSource f = OuvreurSource.factice();
        assertThrows(IllegalArgumentException.class,
                () -> new SessionVideo(HOTE, 0, jeton, APPEL, "alice", "bob", f, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new SessionVideo(HOTE, 5002, jeton, APPEL, "alice", "alice", f, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new SessionVideo(HOTE, 5002, " ", APPEL, "alice", "bob", f, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new SessionVideo(HOTE, 5002, jeton, "appel avec espaces", "alice", "bob", f, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new SessionVideo("", 5002, jeton, APPEL, "alice", "bob", f, null, null));
    }

    /** Mire factice qui compte ses ouvertures et fermetures. */
    private static final class SourceComptee implements OuvreurSource {

        final AtomicInteger ouvertures = new AtomicInteger();
        final AtomicInteger fermetures = new AtomicInteger();

        @Override
        public SourceVideo ouvrir(String utilisateur, BooleanSupplier toujoursVoulue) {
            ouvertures.incrementAndGet();
            CameraFactice mire = new CameraFactice(utilisateur);
            return new SourceVideo() {
                @Override
                public BufferedImage lireImage() throws IOException {
                    return mire.lireImage();
                }

                @Override
                public void close() {
                    mire.close();
                    fermetures.incrementAndGet();
                }
            };
        }
    }

    /** Fenetre d'autorisation simulee : donne les reponses prevues, puis « oui », et note les avertissements. */
    private static final class AutorisationScriptee implements AutorisationCamera {

        final AtomicInteger demandes = new AtomicInteger();
        final List<String> raisons = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final boolean[] reponses;

        AutorisationScriptee(boolean... reponses) {
            this.reponses = reponses;
        }

        @Override
        public boolean demander() {
            int i = demandes.getAndIncrement();
            return i >= reponses.length || reponses[i];
        }

        @Override
        public void cameraIndisponible(String raison) {
            raisons.add(raison);
        }
    }

    /** Omet des fragments entiers pour conserver le cadrage du flux TCP. */
    private static final class ProxyAvecPertes implements AutoCloseable {
        final AtomicInteger perdus = new AtomicInteger();
        private final ServerSocket entree;
        private final Socket sortie;
        private final Thread transfert;

        ProxyAvecPertes(int portRelais, double taux, long graine) throws IOException {
            entree = new ServerSocket(0, 1, InetAddress.getByName(HOTE));
            sortie = new Socket(HOTE, portRelais);
            transfert = Thread.startVirtualThread(() -> {
                Random hasard = new Random(graine);
                try (Socket client = entree.accept();
                     FluxVideoTcp source = new FluxVideoTcp(client);
                     FluxVideoTcp destination = new FluxVideoTcp(sortie)) {
                    Thread.startVirtualThread(() -> {
                        try {
                            while (true) source.envoyer(destination.lire());
                        } catch (IOException fin) {
                            source.close();
                        }
                    });
                    while (true) {
                        byte[] paquet = source.lire();
                        if (hasard.nextDouble() < taux) perdus.incrementAndGet();
                        else destination.envoyer(paquet);
                    }
                } catch (IOException fin) {
                    // Fin de session.
                }
            });
        }

        int port() { return entree.getLocalPort(); }

        @Override
        public void close() throws IOException {
            transfert.interrupt();
            entree.close();
            sortie.close();
        }
    }
}
