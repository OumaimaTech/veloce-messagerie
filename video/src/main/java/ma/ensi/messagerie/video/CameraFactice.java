package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.ConfigurationVideo;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Mire animee (barres de couleur, disque qui tourne, nom et heure) pour les tests et les PC sans webcam.
 * Chaque appel a {@link #lireImage()} dessine une nouvelle image tout de suite, sans attendre.
 */
public final class CameraFactice implements SourceVideo {

    private static final Color[] BARRES = {
            new Color(0xC0C0C0), new Color(0xC0C000), new Color(0x00C0C0), new Color(0x00C000),
            new Color(0xC000C0), new Color(0xC00000), new Color(0x0000C0)
    };
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private final String libelle;
    private final long debut = System.nanoTime();
    private volatile boolean fermee;
    private int numero;

    /** Mire sans nom particulier. */
    public CameraFactice() {
        this("Camera factice");
    }

    /** @param libelle texte affiche sur la mire, par exemple le nom de l'utilisateur */
    public CameraFactice(String libelle) {
        this.libelle = libelle == null || libelle.isBlank() ? "Camera factice" : libelle;
    }

    @Override
    public synchronized BufferedImage lireImage() throws IOException {
        if (fermee) {
            throw new IOException("Camera factice fermee");
        }
        int l = ConfigurationVideo.LARGEUR;
        int h = ConfigurationVideo.HAUTEUR;
        double t = (System.nanoTime() - debut) / 1e9;
        BufferedImage image = new BufferedImage(l, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int largeurBarre = (l + BARRES.length - 1) / BARRES.length;
            for (int i = 0; i < BARRES.length; i++) {
                g.setColor(BARRES[i]);
                g.fillRect(i * largeurBarre, 0, largeurBarre, h * 2 / 3);
            }
            g.setColor(new Color(0x1E2A38));
            g.fillRect(0, h * 2 / 3, l, h - h * 2 / 3);

            // Disque qui fait un tour toutes les 4 secondes : on voit tout de suite si l'image est figee.
            double angle = t * Math.PI / 2;
            int cx = l / 2 + (int) (Math.cos(angle) * 70);
            int cy = h / 3 + (int) (Math.sin(angle) * 45);
            g.setColor(Color.WHITE);
            g.fillOval(cx - 16, cy - 16, 32, 32);
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(3f));
            g.drawOval(cx - 16, cy - 16, 32, 32);

            g.setColor(Color.WHITE);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
            g.drawString(libelle, 12, h * 2 / 3 + 30);
            g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 15));
            g.drawString(LocalTime.now().format(HEURE) + "   #" + numero, 12, h - 14);
        } finally {
            g.dispose();
        }
        numero++;
        return image;
    }

    @Override
    public void close() {
        fermee = true;
    }
}
