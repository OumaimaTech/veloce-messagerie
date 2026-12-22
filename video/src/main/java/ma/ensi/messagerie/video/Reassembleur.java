package ma.ensi.messagerie.video;

import ma.ensi.messagerie.commun.video.ConfigurationVideo;
import ma.ensi.messagerie.commun.video.PaquetVideo;

import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Recolle les fragments d'un emetteur en images JPEG completes.
 * <ul>
 *     <li>au plus {@link ConfigurationVideo#IMAGES_EN_COURS_MAX} images en cours : la plus ancienne est abandonnee ;</li>
 *     <li>des qu'une image est complete, les images incompletes plus anciennes sont abandonnees ;</li>
 *     <li>un fragment d'une image plus ancienne que la derniere livree est ignore.</li>
 * </ul>
 * On prefere sauter une image plutot que d'accumuler du retard. Non thread-safe : un seul thread de reception.
 */
public final class Reassembleur {

    /** Un numero qui recule de plus de 10 secondes d'images veut dire que l'emetteur a redemarre sa session. */
    private static final int ECART_REDEMARRAGE = ConfigurationVideo.IMAGES_PAR_SECONDE * 10;

    private final TreeMap<Integer, ImageEnCours> enCours = new TreeMap<>();
    private int derniereLivree = -1;
    private long imagesLivrees;
    private long imagesAbandonnees;

    /**
     * Ajoute un fragment.
     *
     * @return le JPEG complet si ce fragment termine une image, sinon {@code null}
     */
    public byte[] ajouter(PaquetVideo fragment) {
        Objects.requireNonNull(fragment, "fragment");
        if (fragment.estMaintien()) {
            return null;
        }
        int numero = fragment.numeroImage();
        if (derniereLivree >= 0 && numero <= derniereLivree) {
            if (derniereLivree - numero <= ECART_REDEMARRAGE) {
                return null;
            }
            imagesAbandonnees += enCours.size();
            enCours.clear();
            derniereLivree = -1;
        }
        ImageEnCours image = enCours.get(numero);
        if (image == null) {
            image = new ImageEnCours(fragment.nombreFragments());
            enCours.put(numero, image);
            while (enCours.size() > ConfigurationVideo.IMAGES_EN_COURS_MAX) {
                enCours.pollFirstEntry();
                imagesAbandonnees++;
            }
            if (!enCours.containsKey(numero)) {
                return null;
            }
        } else if (image.nombreFragments() != fragment.nombreFragments()) {
            enCours.remove(numero);
            imagesAbandonnees++;
            return null;
        }
        image.ajouter(fragment.indexFragment(), fragment.donnees());
        if (!image.complete()) {
            return null;
        }
        Map<Integer, ImageEnCours> plusAnciennes = enCours.headMap(numero, true);
        imagesAbandonnees += plusAnciennes.size() - 1;
        plusAnciennes.clear();
        derniereLivree = numero;
        imagesLivrees++;
        return image.assembler();
    }

    /** Nombre d'images commencees mais pas encore completes. */
    public int imagesEnCours() {
        return enCours.size();
    }

    /** Nombre d'images completes livrees depuis la creation. */
    public long imagesLivrees() {
        return imagesLivrees;
    }

    /** Nombre d'images abandonnees (fragments perdus ou arrives trop tard). */
    public long imagesAbandonnees() {
        return imagesAbandonnees;
    }

    private static final class ImageEnCours {

        private final byte[][] fragments;
        private int recus;
        private int taille;

        ImageEnCours(int nombreFragments) {
            this.fragments = new byte[nombreFragments][];
        }

        int nombreFragments() {
            return fragments.length;
        }

        void ajouter(int index, byte[] donnees) {
            if (fragments[index] == null) {
                fragments[index] = donnees;
                recus++;
                taille += donnees.length;
            }
        }

        boolean complete() {
            return recus == fragments.length;
        }

        byte[] assembler() {
            ByteArrayOutputStream sortie = new ByteArrayOutputStream(taille);
            for (byte[] fragment : fragments) {
                sortie.writeBytes(fragment);
            }
            return sortie.toByteArray();
        }
    }
}
