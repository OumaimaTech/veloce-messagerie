package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.CodecPaquetVideo;
import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import ma.ensi.messagerie.commun.video.PaquetVideo;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FragmenteurReassembleurTest {

    private static final String APPEL = "appel-test";
    private static final String JETON = "c".repeat(64);
    private final Fragmenteur fragmenteur = new Fragmenteur(APPEL, "alice", JETON);

    private static byte[] octets(int taille, int graine) {
        byte[] donnees = new byte[taille];
        new Random(graine).nextBytes(donnees);
        return donnees;
    }

    @Test
    void decoupeEnFragmentsDe1200Octets() {
        byte[] jpeg = octets(3_000, 1);

        List<PaquetVideo> fragments = fragmenteur.fragmenter(4, 99L, jpeg);

        assertEquals(1_200, fragmenteur.tailleFragment());
        assertEquals(3, fragments.size());
        assertEquals(1_200, fragments.get(0).donnees().length);
        assertEquals(600, fragments.get(2).donnees().length);
        for (int i = 0; i < 3; i++) {
            assertEquals(i, fragments.get(i).indexFragment());
            assertEquals(3, fragments.get(i).nombreFragments());
            assertEquals(4, fragments.get(i).numeroImage());
            assertTrue(CodecPaquetVideo.encoder(fragments.get(i)).length <= ConfigurationVideo.TAILLE_MAX_PAQUET);
        }
    }

    @Test
    void imageVideOuTropGrandeRefusee() {
        assertThrows(IllegalArgumentException.class, () -> fragmenteur.fragmenter(0, 0L, new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> fragmenteur.fragmenter(0, 0L, new byte[fragmenteur.tailleMaxImage() + 1]));
        assertEquals(ConfigurationVideo.FRAGMENTS_MAX, fragmenteur.fragmenter(0, 0L,
                new byte[fragmenteur.tailleMaxImage()]).size());
    }

    @Test
    void recolleDansLeDesordre() {
        byte[] jpeg = octets(7_777, 2);
        List<PaquetVideo> fragments = new ArrayList<>(fragmenteur.fragmenter(1, 0L, jpeg));
        Collections.shuffle(fragments, new Random(3));
        Reassembleur reassembleur = new Reassembleur();

        byte[] resultat = null;
        for (int i = 0; i < fragments.size(); i++) {
            byte[] r = reassembleur.ajouter(fragments.get(i));
            if (i < fragments.size() - 1) {
                assertNull(r, "image livree trop tot");
            }
            resultat = r;
        }

        assertArrayEquals(jpeg, resultat);
        assertEquals(0, reassembleur.imagesEnCours());
        assertEquals(1, reassembleur.imagesLivrees());
    }

    @Test
    void fragmentEnDoubleNeCassePasLImage() {
        byte[] jpeg = octets(2_500, 4);
        List<PaquetVideo> fragments = fragmenteur.fragmenter(1, 0L, jpeg);
        Reassembleur reassembleur = new Reassembleur();

        assertNull(reassembleur.ajouter(fragments.get(0)));
        assertNull(reassembleur.ajouter(fragments.get(0)));
        assertNull(reassembleur.ajouter(fragments.get(1)));
        assertArrayEquals(jpeg, reassembleur.ajouter(fragments.get(2)));
        assertNull(reassembleur.ajouter(fragments.get(2)), "image deja livree");
    }

    @Test
    void imagePlusRecenteCompleteAbandonneLesIncompletesPlusAnciennes() {
        Reassembleur reassembleur = new Reassembleur();
        List<PaquetVideo> image1 = fragmenteur.fragmenter(1, 0L, octets(2_500, 5));
        List<PaquetVideo> image2 = fragmenteur.fragmenter(2, 0L, octets(1_000, 6));

        reassembleur.ajouter(image1.get(0));
        assertNotNull(reassembleur.ajouter(image2.get(0)));

        assertEquals(0, reassembleur.imagesEnCours());
        assertEquals(1, reassembleur.imagesAbandonnees());
        assertNull(reassembleur.ajouter(image1.get(1)), "un fragment en retard d'une image depassee est ignore");
        assertNull(reassembleur.ajouter(image1.get(2)));
        assertEquals(0, reassembleur.imagesEnCours());
    }

    @Test
    void auPlusTroisImagesEnCours() {
        Reassembleur reassembleur = new Reassembleur();
        for (int numero = 1; numero <= 5; numero++) {
            reassembleur.ajouter(fragmenteur.fragmenter(numero, 0L, octets(2_500, numero)).get(0));
        }

        assertEquals(ConfigurationVideo.IMAGES_EN_COURS_MAX, reassembleur.imagesEnCours());
        assertEquals(2, reassembleur.imagesAbandonnees());
    }

    @Test
    void nombreDeFragmentsIncoherentAbandonneLImage() {
        Reassembleur reassembleur = new Reassembleur();
        reassembleur.ajouter(new PaquetVideo(APPEL, "alice", JETON, 1, 0, 3, 0L, new byte[10]));

        assertNull(reassembleur.ajouter(new PaquetVideo(APPEL, "alice", JETON, 1, 1, 4, 0L, new byte[10])));
        assertEquals(0, reassembleur.imagesEnCours());
        assertEquals(1, reassembleur.imagesAbandonnees());
    }

    @Test
    void emetteurQuiRedemarreEstAccepte() {
        Reassembleur reassembleur = new Reassembleur();
        assertNotNull(reassembleur.ajouter(fragmenteur.fragmenter(5_000, 0L, octets(500, 7)).get(0)));
        // Numero un peu plus ancien : image en retard, ignoree.
        assertNull(reassembleur.ajouter(fragmenteur.fragmenter(4_990, 0L, octets(500, 8)).get(0)));
        // Numero tres ancien : l'emetteur a redemarre, on repart de zero.
        assertNotNull(reassembleur.ajouter(fragmenteur.fragmenter(0, 0L, octets(500, 9)).get(0)));
    }

    @Test
    void maintienIgnore() {
        assertNull(new Reassembleur().ajouter(PaquetVideo.maintien(APPEL, "alice", JETON, 0, 0L)));
    }

    /** Plan 6.5, etape 5 : 10 % de paquets perdus, aucune exception, et des images arrivent quand meme. */
    @Test
    void dixPourCentDePertesAucuneExceptionEtDesImagesArrivent() throws Exception {
        CameraFactice mire = new CameraFactice("pertes");
        Reassembleur reassembleur = new Reassembleur();
        Random hasard = new Random(2026);
        int nombreImages = 200;
        int fragmentsEnvoyes = 0;
        int fragmentsPerdus = 0;
        int imagesCompletes = 0;

        for (int numero = 0; numero < nombreImages; numero++) {
            byte[] jpeg = CodecImage.encoder(mire.lireImage(), ConfigurationVideo.QUALITE_JPEG);
            List<PaquetVideo> fragments = new ArrayList<>(fragmenteur.fragmenter(numero, numero, jpeg));
            Collections.shuffle(fragments, hasard);
            for (PaquetVideo fragment : fragments) {
                fragmentsEnvoyes++;
                if (hasard.nextDouble() < 0.10) {
                    fragmentsPerdus++;
                    continue;
                }
                // On passe par le vrai codec, comme sur le reseau.
                PaquetVideo recu = CodecPaquetVideo.decoder(CodecPaquetVideo.encoder(fragment));
                byte[] image = reassembleur.ajouter(recu);
                if (image != null) {
                    BufferedImage decodee = CodecImage.decoder(image);
                    assertEquals(ConfigurationVideo.LARGEUR, decodee.getWidth());
                    imagesCompletes++;
                }
            }
        }

        double tauxPerte = (double) fragmentsPerdus / fragmentsEnvoyes;
        assertTrue(tauxPerte > 0.07 && tauxPerte < 0.13, "taux de perte simule : " + tauxPerte);
        assertTrue(imagesCompletes >= nombreImages / 10,
                "seulement " + imagesCompletes + " images completes sur " + nombreImages);
        assertEquals(nombreImages, imagesCompletes + reassembleur.imagesAbandonnees() + reassembleur.imagesEnCours());
        assertTrue(reassembleur.imagesEnCours() <= ConfigurationVideo.IMAGES_EN_COURS_MAX);
    }
}
