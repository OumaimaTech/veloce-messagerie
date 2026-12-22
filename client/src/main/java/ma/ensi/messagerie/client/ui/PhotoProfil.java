package ma.ensi.messagerie.client.ui;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Prépare une photo de profil : carré du centre, réduit pour rester léger sur le réseau. */
public final class PhotoProfil {

    private static final int COTE = 256;

    private PhotoProfil() {}

    /** @throws UncheckedIOException si le fichier n'est pas une image */
    public static byte[] preparer(File fichier) {
        try {
            BufferedImage source = ImageIO.read(fichier);
            if (source == null) throw new IOException("Format d'image inconnu");
            int cote = Math.min(source.getWidth(), source.getHeight());
            int x = (source.getWidth() - cote) / 2, y = (source.getHeight() - cote) / 2;
            BufferedImage photo = new BufferedImage(COTE, COTE, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = photo.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, 0, 0, COTE, COTE, x, y, x + cote, y + cote, java.awt.Color.WHITE, null);
            g.dispose();
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(photo, "png", png);
            return png.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
