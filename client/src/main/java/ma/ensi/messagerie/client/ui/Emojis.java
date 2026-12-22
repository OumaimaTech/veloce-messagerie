package ma.ensi.messagerie.client.ui;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Émojis en couleur. JavaFX ne lit pas les couleurs de la police d'émojis de Windows et les dessine en noir.
 * Dans cette police, un émoji est une pile de formes, chacune d'une couleur : la table COLR donne les formes,
 * la table CPAL les couleurs. On les dessine ici l'une sur l'autre dans une image.
 * Sans cette police (autre système), le texte reste affiché normalement.
 */
public final class Emojis {

    private static final Logger LOG = LoggerFactory.getLogger(Emojis.class);
    private static final int COTE = 72;

    private static final Map<String, Optional<Image>> IMAGES = new ConcurrentHashMap<>();

    private Emojis() {}

    /** Police chargée une seule fois, à la première utilisation. */
    private static final class PoliceCouleur {
        static final PoliceCouleur INSTANCE = charger();

        private static final int TAILLE_ENREGISTREMENT = 6;
        private final Font police;
        private final FontRenderContext contexte = new FontRenderContext(null, true, true);
        private final ByteBuffer octets;
        private final int nombreEmojis;
        private final int debutEmojis;
        private final int debutCouches;
        private final int debutCouleurs;

        private static PoliceCouleur charger() {
            Path fichier = Path.of(System.getenv().getOrDefault("WINDIR", "C:\\Windows"), "Fonts", "seguiemj.ttf");
            if (!Files.isReadable(fichier)) return null;
            try {
                return new PoliceCouleur(fichier);
            } catch (Exception e) {
                LOG.warn("Émojis en couleur indisponibles : {}", e.toString());
                return null;
            }
        }

        private PoliceCouleur(Path fichier) throws Exception {
            police = Font.createFont(Font.TRUETYPE_FONT, fichier.toFile()).deriveFont((float) COTE);
            octets = ByteBuffer.wrap(Files.readAllBytes(fichier));
            int colr = table("COLR"), cpal = table("CPAL");
            nombreEmojis = court(colr + 2);
            debutEmojis = colr + octets.getInt(colr + 4);
            debutCouches = colr + octets.getInt(colr + 8);
            debutCouleurs = cpal + octets.getInt(cpal + 8) + 4 * court(cpal + 12);
        }

        private int court(int position) {
            return Short.toUnsignedInt(octets.getShort(position));
        }

        private int table(String nom) {
            int nombre = court(4);
            for (int i = 0; i < nombre; i++) {
                byte[] n = new byte[4];
                octets.get(12 + 16 * i, n);
                if (nom.equals(new String(n, StandardCharsets.US_ASCII))) return octets.getInt(12 + 16 * i + 8);
            }
            throw new IllegalArgumentException("Table absente : " + nom);
        }

        /** Position de l'émoji dans la table COLR, triée par numéro de forme ; -1 s'il n'est pas en couleur. */
        private int chercher(int forme) {
            int bas = 0, haut = nombreEmojis - 1;
            while (bas <= haut) {
                int milieu = (bas + haut) / 2;
                int position = debutEmojis + milieu * TAILLE_ENREGISTREMENT;
                int trouve = court(position);
                if (trouve == forme) return position;
                if (trouve < forme) bas = milieu + 1;
                else haut = milieu - 1;
            }
            return -1;
        }

        /** Les couleurs sont rangées dans l'ordre bleu, vert, rouge, opacité. */
        private Color couleur(int numero) {
            if (numero == 0xFFFF) return Color.BLACK; // « couleur du texte »
            int p = debutCouleurs + 4 * numero;
            return new Color(octets.get(p + 2) & 0xFF, octets.get(p + 1) & 0xFF, octets.get(p) & 0xFF,
                    octets.get(p + 3) & 0xFF);
        }

        Image dessiner(String emoji) {
            char[] texte = emoji.toCharArray();
            GlyphVector formes = police.layoutGlyphVector(contexte, texte, 0, texte.length, Font.LAYOUT_LEFT_TO_RIGHT);
            List<Shape> contours = new ArrayList<>();
            List<Color> couleurs = new ArrayList<>();
            Rectangle2D cadre = null;
            // Une famille est faite de plusieurs personnages, placés côte à côte par la police.
            for (int k = 0; k < formes.getNumGlyphs(); k++) {
                int position = chercher(formes.getGlyphCode(k));
                if (position < 0) continue;
                Point2D place = formes.getGlyphPosition(k);
                int premiere = court(position + 2), nombre = court(position + 4);
                for (int i = 0; i < nombre; i++) {
                    int couche = debutCouches + 4 * (premiere + i);
                    Shape contour = police.createGlyphVector(contexte, new int[]{court(couche)})
                            .getOutline((float) place.getX(), (float) place.getY());
                    contours.add(contour);
                    couleurs.add(couleur(court(couche + 2)));
                    Rectangle2D r = contour.getBounds2D();
                    if (!r.isEmpty()) cadre = cadre == null ? r : cadre.createUnion(r);
                }
            }
            if (cadre == null) return null;
            BufferedImage image = new BufferedImage(COTE, COTE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            double echelle = (COTE - 2) / Math.max(cadre.getWidth(), cadre.getHeight());
            g.translate(COTE / 2.0, COTE / 2.0);
            g.scale(echelle, echelle);
            g.translate(-cadre.getCenterX(), -cadre.getCenterY());
            for (int i = 0; i < contours.size(); i++) {
                g.setColor(couleurs.get(i));
                g.fill(contours.get(i));
            }
            g.dispose();
            return SwingFXUtils.toFXImage(image, null);
        }
    }

    /** Charge la police à l'avance pour que le premier message ne fige pas l'écran. */
    public static void preparer(String... emojis) {
        Thread t = new Thread(() -> {
            for (String e : emojis) image(e);
        }, "emojis");
        t.setDaemon(true);
        t.start();
    }

    /** Vide si ce n'est pas un émoji, ou s'il n'existe pas en couleur sur cet ordinateur. */
    public static Optional<Image> image(String caractere) {
        int code = caractere.codePointAt(0);
        // Avant U+2600, Unicode classe aussi comme émojis des chiffres et des signes de l'interface (▶, ©).
        if (code < 0x2600 || !Character.isEmoji(code)) return Optional.empty();
        return IMAGES.computeIfAbsent(caractere, c -> PoliceCouleur.INSTANCE == null ? Optional.empty()
                : Optional.ofNullable(PoliceCouleur.INSTANCE.dessiner(c)));
    }

    /** L'émoji seul, à la taille voulue ; en noir et blanc à défaut. */
    public static void poser(Labeled cible, String emoji, double taille) {
        Optional<Image> image = image(emoji);
        cible.setText(image.isPresent() ? "" : emoji);
        cible.setGraphic(image.map(i -> vue(i, taille)).orElse(null));
    }

    private static ImageView vue(Image image, double taille) {
        ImageView v = new ImageView(image);
        v.setFitWidth(taille);
        v.setFitHeight(taille);
        v.setSmooth(true);
        return v;
    }

    /** Découpe en caractères visibles : un émoji peut être formé de plusieurs codes (famille, drapeau, teinte). */
    static List<String> decouper(String texte) {
        List<String> morceaux = new ArrayList<>();
        BreakIterator it = BreakIterator.getCharacterInstance();
        it.setText(texte);
        int debut = it.first();
        for (int fin = it.next(); fin != BreakIterator.DONE; debut = fin, fin = it.next()) {
            morceaux.add(texte.substring(debut, fin));
        }
        return morceaux;
    }

    /** Texte sur plusieurs lignes, avec les émojis en couleur. */
    public static void ecrire(Label label, String texte, double largeurMax) {
        ecrire(label, texte, largeurMax, Integer.MAX_VALUE);
    }

    /**
     * Le label garde sa police et sa couleur ; sans émoji, il se comporte comme d'habitude.
     *
     * @param caracteresMax coupe le texte avec « … », pour un aperçu sur une ligne
     */
    public static void ecrire(Label label, String texte, double largeurMax, int caracteresMax) {
        List<String> morceaux = decouper(texte);
        if (morceaux.stream().noneMatch(m -> image(m).isPresent())) {
            label.setGraphic(null);
            label.setText(texte);
            return;
        }
        Ligne ligne = new Ligne(largeurMax);
        StringBuilder courant = new StringBuilder();
        boolean seulsEmojis = morceaux.size() <= 3 && caracteresMax == Integer.MAX_VALUE
                && morceaux.stream().allMatch(m -> image(m).isPresent());
        for (int i = 0; i < morceaux.size(); i++) {
            if (i == caracteresMax) {
                courant.append('…');
                break;
            }
            Optional<Image> image = image(morceaux.get(i));
            if (image.isEmpty()) {
                courant.append(morceaux.get(i));
                continue;
            }
            ajouterTexte(ligne, label, courant);
            ImageView v = vue(image.get(), 0);
            // Un message fait seulement d'émojis les montre en grand.
            v.fitWidthProperty().bind(label.fontProperty().map(f -> f.getSize() * (seulsEmojis ? 2.6 : 1.3)));
            v.fitHeightProperty().bind(v.fitWidthProperty());
            v.translateYProperty().bind(v.fitHeightProperty().multiply(seulsEmojis ? 0 : 0.16));
            ligne.getChildren().add(v);
        }
        ajouterTexte(ligne, label, courant);
        label.setText("");
        label.setGraphic(ligne);
    }

    private static void ajouterTexte(TextFlow ligne, Label label, StringBuilder courant) {
        if (courant.isEmpty()) return;
        Text t = new Text(courant.toString());
        t.fontProperty().bind(label.fontProperty());
        t.fillProperty().bind(label.textFillProperty());
        ligne.getChildren().add(t);
        courant.setLength(0);
    }

    /** TextFlow qui revient à la ligne à une largeur donnée, même quand son parent ne la lui impose pas. */
    private static final class Ligne extends TextFlow {
        private final double largeurMax;

        Ligne(double largeurMax) {
            this.largeurMax = largeurMax;
        }

        @Override
        protected double computePrefWidth(double hauteur) {
            return Math.min(largeurMax, super.computePrefWidth(hauteur));
        }

        @Override
        protected double computePrefHeight(double largeur) {
            return super.computePrefHeight(largeur < 0 ? prefWidth(-1) : largeur);
        }
    }
}
