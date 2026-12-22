package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodecImageTest {

    @Test
    void mireCompresseeTientLargementDansLesFragments() throws IOException {
        CameraFactice mire = new CameraFactice("test");
        BufferedImage image = mire.lireImage();

        byte[] jpeg = CodecImage.encoder(image, ConfigurationVideo.QUALITE_JPEG);
        BufferedImage relue = CodecImage.decoder(jpeg);

        assertEquals(ConfigurationVideo.LARGEUR, relue.getWidth());
        assertEquals(ConfigurationVideo.HAUTEUR, relue.getHeight());
        assertTrue(jpeg.length < ConfigurationVideo.FRAGMENTS_MAX * ConfigurationVideo.TAILLE_MAX_FRAGMENT,
                "JPEG de " + jpeg.length + " octets");
    }

    @Test
    void qualiteReduiteDonneUnFichierPlusPetit() throws IOException {
        BufferedImage image = new CameraFactice().lireImage();

        byte[] normal = CodecImage.encoder(image, ConfigurationVideo.QUALITE_JPEG);
        byte[] reduit = CodecImage.encoder(image, ConfigurationVideo.QUALITE_JPEG_REDUITE);

        assertTrue(reduit.length < normal.length);
    }

    @Test
    void imageAvecTransparenceEstAcceptee() throws IOException {
        BufferedImage argb = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
        argb.setRGB(10, 10, new Color(255, 0, 0, 128).getRGB());

        BufferedImage relue = CodecImage.decoder(CodecImage.encoder(argb, 0.8f));

        assertEquals(64, relue.getWidth());
    }

    @Test
    void octetsQuiNeSontPasUneImageSontRefuses() {
        assertThrows(IOException.class, () -> CodecImage.decoder(new byte[]{1, 2, 3, 4}));
        assertThrows(IOException.class, () -> CodecImage.decoder(new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> CodecImage.encoder(new BufferedImage(4, 4,
                BufferedImage.TYPE_INT_RGB), 1.5f));
    }

    @Test
    void ajusterRecadreUneImage169SansLaDeformer() {
        BufferedImage large = new BufferedImage(1280, 720, BufferedImage.TYPE_3BYTE_BGR);
        // Bandes rouges sur les bords gauche et droit : elles doivent disparaitre au recadrage.
        for (int y = 0; y < 720; y++) {
            for (int x = 0; x < 100; x++) {
                large.setRGB(x, y, Color.RED.getRGB());
                large.setRGB(1279 - x, y, Color.RED.getRGB());
            }
        }

        BufferedImage ajustee = CodecImage.ajuster(large, 320, 240);

        assertEquals(320, ajustee.getWidth());
        assertEquals(240, ajustee.getHeight());
        assertEquals(BufferedImage.TYPE_INT_RGB, ajustee.getType());
        assertEquals(0, ajustee.getRGB(2, 120) & 0xFFFFFF, "le bord gauche rouge a ete recadre");
    }

    @Test
    void mireFermeeNeDonnePlusDImage() throws IOException {
        CameraFactice mire = new CameraFactice();
        mire.lireImage();
        mire.close();

        assertThrows(IOException.class, mire::lireImage);
    }
}
