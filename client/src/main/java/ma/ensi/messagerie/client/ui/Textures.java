package ma.ensi.messagerie.client.ui;

import javafx.geometry.Rectangle2D;
import javafx.geometry.VPos;
import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BackgroundPosition;
import javafx.scene.layout.BackgroundRepeat;
import javafx.scene.layout.BackgroundSize;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Textures générées par le code : ciel flouté, motifs, illustrations et avatars. */
public final class Textures {

    private static final Color[][] PALETTE = {
            {Color.web("#7ab8ff"), Color.web("#2b7de9")},
            {Color.web("#ff9a8b"), Color.web("#ff6a88")},
            {Color.web("#ffc46b"), Color.web("#ff8f5a")},
            {Color.web("#9be7c4"), Color.web("#3fb98a")},
            {Color.web("#c6a8ff"), Color.web("#8a63ff")},
            {Color.web("#f7b0d0"), Color.web("#e86aa6")}
    };

    private static Image motif;
    private static Image ciel;
    private static Image icone;
    private static Image motifClair;
    private static final Map<String, Image> AVATARS = new HashMap<>();

    private Textures() {}

    /** Icône de l'application, découpée dans le logo Veloce. */
    public static Image icone() {
        if (icone == null) {
            icone = new Image(Textures.class.getResource("images/icone-veloce.png").toExternalForm());
        }
        return icone;
    }

    /**
     * Ajoute un ciel bleu nuageux, flouté et légèrement granuleux, comme première couche du conteneur.
     * Une couche à part, car la feuille de style par défaut de JavaFX écrase le fond posé par le code.
     */
    public static void fondCiel(StackPane conteneur) {
        if (ciel == null) ciel = genererCiel(1400, 900, 21);
        Region fond = new Region();
        fond.setBackground(new Background(new BackgroundImage(ciel, BackgroundRepeat.NO_REPEAT,
                BackgroundRepeat.NO_REPEAT, BackgroundPosition.CENTER,
                new BackgroundSize(100, 100, true, true, false, true))));
        fond.setMinSize(0, 0);
        fond.setMouseTransparent(true);
        conteneur.getChildren().add(0, fond);
    }

    static Image genererCiel(int w, int h, long graine) {
        int marge = 60;
        Canvas c = new Canvas(w + 2 * marge, h + 2 * marge);
        GraphicsContext g = c.getGraphicsContext2D();
        g.setFill(new LinearGradient(0, 0, 0.35, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#5aa2ee")),
                new Stop(0.5, Color.web("#9cc7f4")),
                new Stop(1, Color.web("#dcecfb"))));
        g.fillRect(0, 0, c.getWidth(), c.getHeight());
        Random r = new Random(graine);
        for (int i = 0; i < 16; i++) {
            double cx = r.nextDouble() * c.getWidth();
            double cy = r.nextDouble() * c.getHeight() * 0.95;
            double rayon = w * (0.07 + r.nextDouble() * 0.16);
            g.setFill(new RadialGradient(0, 0, cx, cy, rayon, false, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.rgb(255, 255, 255, 0.75)),
                    new Stop(1, Color.rgb(255, 255, 255, 0))));
            g.fillRect(cx - rayon, cy - rayon, 2 * rayon, 2 * rayon);
        }
        Color[] touches = {Color.WHITE, Color.web("#d6e8fc"), Color.web("#8fbcf0"), Color.web("#eef5fe")};
        for (int i = 0; i < 1400; i++) {
            double x = r.nextDouble() * c.getWidth();
            double y = r.nextDouble() * c.getHeight();
            double longueur = 18 + r.nextDouble() * 46;
            double largeur = 5 + r.nextDouble() * 9;
            g.save();
            g.translate(x, y);
            g.rotate(-20 + r.nextDouble() * 40);
            g.setFill(touches[r.nextInt(touches.length)].deriveColor(0, 1, 1, 0.16));
            g.fillOval(-longueur / 2, -largeur / 2, longueur, largeur);
            g.restore();
        }
        c.setEffect(new GaussianBlur(14));
        SnapshotParameters p = new SnapshotParameters();
        p.setViewport(new Rectangle2D(marge, marge, w, h));
        WritableImage flou = c.snapshot(p, null);
        WritableImage grain = new WritableImage(w, h);
        PixelReader pr = flou.getPixelReader();
        PixelWriter pw = grain.getPixelWriter();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int px = pr.getArgb(x, y);
                double n = r.nextGaussian() * 4;
                pw.setArgb(x, y, 0xFF000000 | borne((px >> 16 & 255) + n) << 16
                        | borne((px >> 8 & 255) + n) << 8 | borne((px & 255) + n));
            }
        }
        return grain;
    }

    private static int borne(double v) {
        return (int) Math.max(0, Math.min(255, v));
    }

    /**
     * Ajoute le papier peint de la conversation comme première couche du conteneur :
     * fond beige avec de petits motifs dessinés au trait, répétés en mosaïque.
     */
    public static void fondChat(StackPane conteneur) {
        Region fond = new Region();
        fond.setBackground(new Background(new BackgroundImage(motif(), BackgroundRepeat.REPEAT,
                BackgroundRepeat.REPEAT, BackgroundPosition.DEFAULT, BackgroundSize.DEFAULT)));
        fond.setMinSize(0, 0);
        fond.setMouseTransparent(true);
        conteneur.getChildren().add(0, fond);
    }

    /** Même motif, en traits blancs transparents, pour les surfaces vertes. */
    public static void fondMotifClair(StackPane conteneur) {
        if (motifClair == null) motifClair = genererMotif(360, 11, null, Color.rgb(255, 255, 255, 0.16));
        Region fond = new Region();
        fond.setBackground(new Background(new BackgroundImage(motifClair, BackgroundRepeat.REPEAT,
                BackgroundRepeat.REPEAT, BackgroundPosition.DEFAULT, BackgroundSize.DEFAULT)));
        fond.setMinSize(0, 0);
        fond.setMouseTransparent(true);
        conteneur.getChildren().add(0, fond);
    }

    private static Image motif() {
        if (motif == null) motif = genererMotif(360, 7, Color.web("#eaf2fc"), Color.web("#cfdff3"));
        return motif;
    }

    static Image genererMotif(int t, long graine, Color fondCouleur, Color trait) {
        Canvas c = new Canvas(t, t);
        GraphicsContext g = c.getGraphicsContext2D();
        if (fondCouleur != null) {
            g.setFill(fondCouleur);
            g.fillRect(0, 0, t, t);
        }
        g.setStroke(trait);
        g.setLineWidth(1.4);
        Random r = new Random(graine);
        int pas = 60;
        for (int y = 0; y < t; y += pas) {
            for (int x = 0; x < t; x += pas) {
                double cx = x + pas / 2.0 + (r.nextDouble() - 0.5) * 16;
                double cy = y + pas / 2.0 + (r.nextDouble() - 0.5) * 16;
                g.save();
                g.translate(cx, cy);
                g.rotate(r.nextDouble() * 360);
                dessinerPictogramme(g, r.nextInt(6));
                g.restore();
            }
        }
        return transparent(c);
    }

    private static void dessinerPictogramme(GraphicsContext g, int type) {
        switch (type) {
            case 0 -> { g.strokeRoundRect(-11, -8, 22, 15, 6, 6); g.strokeLine(-5, 7, -8, 12); }
            case 1 -> { g.strokeOval(-9, -9, 18, 18); g.strokeArc(-5, -3, 10, 7, 200, 140, javafx.scene.shape.ArcType.OPEN); }
            case 2 -> { g.strokeRoundRect(-6, -11, 12, 22, 4, 4); g.strokeLine(-2, 8, 2, 8); }
            case 3 -> {
                double[] xs = new double[10], ys = new double[10];
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI / 5 * i - Math.PI / 2, rr = i % 2 == 0 ? 10 : 4.5;
                    xs[i] = Math.cos(a) * rr; ys[i] = Math.sin(a) * rr;
                }
                g.strokePolygon(xs, ys, 10);
            }
            case 4 -> { g.strokeOval(-10, -4, 8, 8); g.strokeOval(2, -4, 8, 8); g.strokeLine(-2, 0, 2, 0); }
            default -> { g.strokeLine(-9, 6, 9, -6); g.strokeOval(5, -10, 6, 6); g.strokeLine(-9, 6, -6, 10); }
        }
    }

    /** Logo de l'application : une bulle blanche avec trois points, sur un disque vert. */
    public static Image logo(int t) {
        Canvas c = new Canvas(t, t);
        GraphicsContext g = c.getGraphicsContext2D();
        g.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#5aa9f0")), new Stop(1, Color.web("#2b7de9"))));
        g.fillOval(0, 0, t, t);
        double u = t / 64.0;
        g.setFill(Color.WHITE);
        g.fillRoundRect(14 * u, 17 * u, 36 * u, 26 * u, 14 * u, 14 * u);
        g.fillPolygon(new double[]{20 * u, 30 * u, 16 * u}, new double[]{40 * u, 42 * u, 50 * u}, 3);
        g.setFill(Color.web("#2b7de9"));
        for (int i = 0; i < 3; i++) g.fillOval((22 + i * 8) * u, 27 * u, 5.5 * u, 5.5 * u);
        return transparent(c);
    }

    /** Illustration de l'écran de connexion : un téléphone avec une conversation. */
    public static Image illustrationConnexion() {
        double w = 300, h = 330;
        Canvas c = new Canvas(w, h);
        GraphicsContext g = c.getGraphicsContext2D();
        g.setFill(Color.rgb(255, 255, 255, 0.12));
        g.fillOval(10, 40, 280, 280);

        g.save();
        g.translate(150, 170);
        g.rotate(-8);
        g.setFill(Color.rgb(0, 0, 0, 0.18));
        g.fillRoundRect(-86, -136, 180, 282, 30, 30);
        g.setFill(Color.web("#111b21"));
        g.fillRoundRect(-92, -142, 180, 282, 30, 30);
        g.setFill(Color.web("#eaf3fd"));
        g.fillRoundRect(-84, -132, 164, 262, 22, 22);
        g.setFill(Color.web("#2b7de9"));
        g.fillRoundRect(-84, -132, 164, 40, 22, 22);
        g.fillRect(-84, -110, 164, 18);
        g.setFill(Color.WHITE);
        g.fillOval(-74, -122, 20, 20);
        g.fillRoundRect(-48, -118, 60, 7, 6, 6);
        g.setFill(Color.rgb(255, 255, 255, 0.6));
        g.fillRoundRect(-48, -107, 36, 5, 5, 5);

        bulle(g, -76, -78, 96, 26, false);
        bulle(g, -18, -44, 90, 26, true);
        bulle(g, -76, -10, 120, 38, false);
        bulle(g, -6, 36, 78, 26, true);
        g.setFill(Color.WHITE);
        g.fillRoundRect(-76, 72, 44, 22, 12, 12);
        g.setFill(Color.web("#8696a0"));
        for (int i = 0; i < 3; i++) g.fillOval(-68 + i * 10, 80, 6, 6);
        g.restore();

        g.setFill(Color.WHITE);
        g.fillOval(224, 52, 54, 54);
        g.setStroke(Color.web("#2b7de9"));
        g.setLineWidth(3.2);
        g.strokePolyline(new double[]{236, 243, 255}, new double[]{80, 87, 72}, 3);
        g.strokePolyline(new double[]{246, 253, 265}, new double[]{80, 87, 72}, 3);

        g.setFill(Color.web("#ffbc38"));
        g.fillOval(26, 248, 46, 46);
        g.setFill(Color.WHITE);
        g.fillRoundRect(37, 263, 17, 13, 4, 4);
        g.fillPolygon(new double[]{54, 62, 62, 54}, new double[]{267, 262, 277, 272}, 4);
        return transparent(c);
    }

    private static void bulle(GraphicsContext g, double x, double y, double w, double h, boolean moi) {
        g.setFill(moi ? Color.web("#dcebff") : Color.WHITE);
        g.fillRoundRect(x, y, w, h, 12, 12);
        g.setFill(moi ? Color.web("#a9c9f5") : Color.web("#d1d7db"));
        double lignes = Math.max(1, Math.floor((h - 10) / 12));
        for (int i = 0; i < lignes; i++) {
            double l = (i == lignes - 1 && lignes > 1) ? w * 0.45 : w - 18;
            g.fillRoundRect(x + 9, y + 9 + i * 12, l, 6, 6, 6);
        }
    }

    /** Illustration de l'écran vide : un ordinateur et deux bulles. */
    public static Image illustrationAccueil() {
        double w = 320, h = 210;
        Canvas c = new Canvas(w, h);
        GraphicsContext g = c.getGraphicsContext2D();
        g.setFill(Color.web("#e3efff"));
        g.fillOval(40, 10, 240, 190);
        g.setFill(Color.web("#41525d"));
        g.fillRoundRect(70, 40, 180, 116, 14, 14);
        g.setFill(Color.web("#eaf3fd"));
        g.fillRoundRect(78, 48, 164, 100, 8, 8);
        g.setFill(Color.web("#41525d"));
        g.fillPolygon(new double[]{140, 180, 188, 132}, new double[]{156, 156, 178, 178}, 4);
        g.fillRoundRect(112, 176, 96, 8, 8, 8);
        bulle(g, 88, 60, 84, 24, false);
        bulle(g, 146, 92, 84, 24, true);
        bulle(g, 88, 122, 60, 18, false);

        g.setFill(Color.web("#2b7de9"));
        g.fillRoundRect(228, 18, 62, 40, 18, 18);
        g.fillPolygon(new double[]{238, 250, 234}, new double[]{54, 56, 68}, 3);
        g.setFill(Color.WHITE);
        for (int i = 0; i < 3; i++) g.fillOval(243 + i * 12, 34, 8, 8);

        g.setFill(Color.web("#ffb547"));
        g.fillOval(26, 112, 44, 44);
        g.setFill(Color.WHITE);
        g.fillRoundRect(37, 126, 16, 12, 4, 4);
        g.fillPolygon(new double[]{53, 60, 60, 53}, new double[]{129, 125, 139, 135}, 4);
        return transparent(c);
    }

    private static Image transparent(Canvas c) {
        SnapshotParameters sp = new SnapshotParameters();
        sp.setFill(Color.TRANSPARENT);
        return c.snapshot(sp, null);
    }

    /** Photo recadrée dans un disque, à la place des initiales. */
    public static Image rond(Image photo, int t) {
        Canvas c = new Canvas(t, t);
        GraphicsContext g = c.getGraphicsContext2D();
        g.beginPath();
        g.arc(t / 2.0, t / 2.0, t / 2.0, t / 2.0, 0, 360);
        g.closePath();
        g.clip();
        g.drawImage(photo, 0, 0, t, t);
        return transparent(c);
    }

    public static Image avatar(String nom, int taille) {
        return AVATARS.computeIfAbsent(nom + "@" + taille, k -> dessinerAvatar(nom, taille));
    }

    private static Image dessinerAvatar(String nom, int t) {
        Canvas c = new Canvas(t, t);
        GraphicsContext g = c.getGraphicsContext2D();
        int h = 0;
        for (char ch : nom.toLowerCase().toCharArray()) h = h * 7 + ch;
        Color[] p = PALETTE[Math.floorMod(h, PALETTE.length)];
        g.setFill(new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, p[0]), new Stop(1, p[1])));
        g.fillOval(0, 0, t, t);
        g.setFont(Font.font("Segoe UI", FontWeight.BOLD, t * 0.36));
        g.setTextAlign(TextAlignment.CENTER);
        g.setTextBaseline(VPos.CENTER);
        g.setFill(Color.WHITE);
        g.fillText(initiales(nom), t / 2.0, t / 2.0);
        SnapshotParameters sp = new SnapshotParameters();
        sp.setFill(Color.TRANSPARENT);
        return c.snapshot(sp, null);
    }

    public static String initiales(String nom) {
        String[] mots = nom.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String m : mots) {
            if (!m.isEmpty() && sb.length() < 2) sb.append(Character.toUpperCase(m.charAt(0)));
        }
        if (sb.length() == 1 && mots[0].length() > 1) sb.append(Character.toUpperCase(mots[0].charAt(1)));
        return sb.toString();
    }

}
