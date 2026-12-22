package ma.ensi.messagerie.video;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Objects;

/** Compression JPEG des images avec ImageIO, entierement en memoire (aucun fichier temporaire). */
public final class CodecImage {

    private CodecImage() {
    }

    /**
     * Compresse une image en JPEG.
     *
     * @param qualite entre 0 (tres compresse) et 1 (meilleure qualite)
     */
    public static byte[] encoder(BufferedImage image, float qualite) throws IOException {
        Objects.requireNonNull(image, "image");
        if (qualite < 0f || qualite > 1f) {
            throw new IllegalArgumentException("La qualite JPEG doit etre comprise entre 0 et 1");
        }
        BufferedImage rgb = image.getType() == BufferedImage.TYPE_INT_RGB
                || image.getType() == BufferedImage.TYPE_3BYTE_BGR ? image : copierEnRgb(image);
        Iterator<ImageWriter> ecrivains = ImageIO.getImageWritersByFormatName("jpeg");
        if (!ecrivains.hasNext()) {
            throw new IOException("Aucun encodeur JPEG disponible");
        }
        ImageWriter ecrivain = ecrivains.next();
        ByteArrayOutputStream octets = new ByteArrayOutputStream(16_384);
        try (MemoryCacheImageOutputStream sortie = new MemoryCacheImageOutputStream(octets)) {
            ImageWriteParam parametres = ecrivain.getDefaultWriteParam();
            parametres.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            parametres.setCompressionQuality(qualite);
            ecrivain.setOutput(sortie);
            ecrivain.write(null, new IIOImage(rgb, null, null), parametres);
        } finally {
            ecrivain.dispose();
        }
        return octets.toByteArray();
    }

    /** Decompresse un JPEG ; leve IOException si les octets ne forment pas une image. */
    public static BufferedImage decoder(byte[] jpeg) throws IOException {
        Objects.requireNonNull(jpeg, "jpeg");
        MemoryCacheImageInputStream entree = new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg));
        BufferedImage image;
        try {
            // ImageIO.read ferme lui-meme le flux, sauf quand il renvoie null.
            image = ImageIO.read(entree);
        } catch (RuntimeException e) {
            throw new IOException("Image JPEG illisible", e);
        }
        if (image == null) {
            entree.close();
            throw new IOException("Image JPEG illisible");
        }
        return image;
    }

    /**
     * Renvoie une nouvelle image RGB aux dimensions demandees : l'image est agrandie ou reduite pour couvrir le
     * cadre, puis recadree au centre (pas de deformation si la webcam est en 16/9).
     */
    public static BufferedImage ajuster(BufferedImage source, int largeur, int hauteur) {
        Objects.requireNonNull(source, "source");
        if (largeur <= 0 || hauteur <= 0) {
            throw new IllegalArgumentException("Dimensions invalides");
        }
        double echelle = Math.max((double) largeur / source.getWidth(), (double) hauteur / source.getHeight());
        int l = (int) Math.ceil(source.getWidth() * echelle);
        int h = (int) Math.ceil(source.getHeight() * echelle);
        BufferedImage resultat = new BufferedImage(largeur, hauteur, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = resultat.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, (largeur - l) / 2, (hauteur - h) / 2, l, h, null);
        } finally {
            g.dispose();
        }
        return resultat;
    }

    private static BufferedImage copierEnRgb(BufferedImage image) {
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.drawImage(image, 0, 0, null);
        } finally {
            g.dispose();
        }
        return rgb;
    }
}
