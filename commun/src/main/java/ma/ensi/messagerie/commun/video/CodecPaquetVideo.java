package ma.ensi.messagerie.commun.video;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Objects;

/**
 * Encode et decode les paquets TCP video (plan commun, section 4.6), sur le modele de CodecPaquetAudio.
 *
 * <pre>
 * [MAGIE "MSGV"][version 1][appelId][jeton][expediteur][numeroImage int][indexFragment u8][nombreFragments u8]
 * [horodatage long][IV 12][longueur u16][JPEG chiffre AES-GCM + tag 16]
 * </pre>
 * Chaines : 1 octet de longueur puis UTF-8 (128 octets au plus). L'en-tete en clair est authentifie (AAD) ;
 * la cle est SHA-256(jeton), comme pour l'audio en V1.
 */
public final class CodecPaquetVideo {

    private static final int MAGIE = 0x4D534756;
    private static final int VERSION = 1;
    private static final int TAILLE_IV = 12;
    private static final int TAILLE_TAG_BITS = 128;
    private static final int TAILLE_TAG_OCTETS = TAILLE_TAG_BITS / 8;
    private static final int LONGUEUR_MAX_CHAMPS = 128;
    /** numeroImage (4) + indexFragment (1) + nombreFragments (1) + horodatage (8). */
    private static final int TAILLE_CHAMPS_FIXES = 14;
    /** MAGIE (4) + version (1) + 3 longueurs de chaine (3) + champs fixes + IV + longueur (2) + tag. */
    private static final int SURCOUT_SANS_CHAINES = 4 + 1 + 3 + TAILLE_CHAMPS_FIXES + TAILLE_IV + 2 + TAILLE_TAG_OCTETS;
    private static final SecureRandom ALEATOIRE = new SecureRandom();

    private CodecPaquetVideo() {
    }

    /**
     * Nombre maximal d'octets de JPEG par fragment pour que le paquet complet tienne dans
     * {@link ConfigurationVideo#TAILLE_MAX_PAQUET}.
     */
    public static int tailleMaxDonnees(String appelId, String jeton, String expediteur) {
        int chaines = octets(appelId).length + octets(jeton).length + octets(expediteur).length;
        int disponible = ConfigurationVideo.TAILLE_MAX_PAQUET - SURCOUT_SANS_CHAINES - chaines;
        if (disponible <= 0) {
            throw new IllegalArgumentException("En-tete video trop long");
        }
        return Math.min(ConfigurationVideo.TAILLE_MAX_FRAGMENT, disponible);
    }

    /** Chiffre et encode un paquet. */
    public static byte[] encoder(PaquetVideo paquet) {
        Objects.requireNonNull(paquet, "paquet");
        try {
            ByteArrayOutputStream octetsEntete = new ByteArrayOutputStream(160);
            DataOutputStream entete = new DataOutputStream(octetsEntete);
            entete.writeInt(MAGIE);
            entete.writeByte(VERSION);
            ecrireChaine(entete, paquet.appelId());
            ecrireChaine(entete, paquet.jeton());
            ecrireChaine(entete, paquet.expediteur());
            entete.writeInt(paquet.numeroImage());
            entete.writeByte(paquet.indexFragment());
            entete.writeByte(paquet.nombreFragments());
            entete.writeLong(paquet.horodatage());
            entete.flush();
            byte[] aad = octetsEntete.toByteArray();

            byte[] iv = new byte[TAILLE_IV];
            ALEATOIRE.nextBytes(iv);
            Cipher chiffreur = Cipher.getInstance("AES/GCM/NoPadding");
            chiffreur.init(Cipher.ENCRYPT_MODE, cleDepuisJeton(paquet.jeton()),
                    new GCMParameterSpec(TAILLE_TAG_BITS, iv));
            chiffreur.updateAAD(aad);
            byte[] chiffre = chiffreur.doFinal(paquet.donnees());

            int taille = aad.length + TAILLE_IV + 2 + chiffre.length;
            if (taille > ConfigurationVideo.TAILLE_MAX_PAQUET) {
                throw new IllegalArgumentException("Paquet video trop grand : " + taille + " octets");
            }
            ByteBuffer sortie = ByteBuffer.allocate(taille);
            sortie.put(aad);
            sortie.put(iv);
            sortie.putShort((short) chiffre.length);
            sortie.put(chiffre);
            return sortie.array();
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Chiffrement video impossible", e);
        }
    }

    /** Lit l'en-tete en clair, sans dechiffrer : utilise par le relais. */
    public static EntetePaquetVideo lireEntete(byte[] paquet) {
        Objects.requireNonNull(paquet, "paquet");
        return lireEntete(paquet, 0, paquet.length);
    }

    /** Lit l'en-tete en clair d'une partie de tableau, sans dechiffrer. */
    public static EntetePaquetVideo lireEntete(byte[] paquet, int offset, int longueur) {
        Lecture l = analyser(paquet, offset, longueur);
        return new EntetePaquetVideo(l.appelId(), l.jeton(), l.expediteur(), l.numeroImage(), l.indexFragment(),
                l.nombreFragments());
    }

    /** Decode et dechiffre un paquet ; leve IllegalArgumentException s'il est invalide ou altere. */
    public static PaquetVideo decoder(byte[] paquet) {
        Objects.requireNonNull(paquet, "paquet");
        return decoder(paquet, 0, paquet.length);
    }

    /** Decode et dechiffre une partie de tableau ; leve IllegalArgumentException si elle est invalide ou alteree. */
    public static PaquetVideo decoder(byte[] paquet, int offset, int longueur) {
        Lecture l = analyser(paquet, offset, longueur);
        try {
            byte[] iv = Arrays.copyOfRange(paquet, l.debutIv(), l.debutIv() + TAILLE_IV);
            byte[] aad = Arrays.copyOfRange(paquet, offset, l.debutIv());
            Cipher dechiffreur = Cipher.getInstance("AES/GCM/NoPadding");
            dechiffreur.init(Cipher.DECRYPT_MODE, cleDepuisJeton(l.jeton()), new GCMParameterSpec(TAILLE_TAG_BITS, iv));
            dechiffreur.updateAAD(aad);
            byte[] clair = dechiffreur.doFinal(paquet, l.debutChiffre(), l.fin() - l.debutChiffre());
            return new PaquetVideo(l.appelId(), l.expediteur(), l.jeton(), l.numeroImage(), l.indexFragment(),
                    l.nombreFragments(), l.horodatage(), clair);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Paquet video non authentifie", e);
        }
    }

    private static Lecture analyser(byte[] paquet, int offset, int longueur) {
        if (paquet == null || offset < 0 || longueur <= 0 || offset + longueur > paquet.length
                || longueur > ConfigurationVideo.TAILLE_MAX_PAQUET) {
            throw new IllegalArgumentException("Paquet video invalide");
        }
        ByteBuffer tampon = ByteBuffer.wrap(paquet, offset, longueur);
        try {
            if (tampon.remaining() < 5 || tampon.getInt() != MAGIE || tampon.get() != VERSION) {
                throw new IllegalArgumentException("En-tete video invalide");
            }
            String appelId = lireChaine(tampon);
            String jeton = lireChaine(tampon);
            String expediteur = lireChaine(tampon);
            if (tampon.remaining() < TAILLE_CHAMPS_FIXES + TAILLE_IV + 2 + TAILLE_TAG_OCTETS) {
                throw new IllegalArgumentException("Paquet video tronque");
            }
            int numeroImage = tampon.getInt();
            int indexFragment = tampon.get() & 0xFF;
            int nombreFragments = tampon.get() & 0xFF;
            long horodatage = tampon.getLong();
            if (numeroImage < 0 || nombreFragments > ConfigurationVideo.FRAGMENTS_MAX
                    || (nombreFragments == 0 ? indexFragment != 0 : indexFragment >= nombreFragments)) {
                throw new IllegalArgumentException("Position de fragment video invalide");
            }
            int debutIv = tampon.position();
            tampon.position(debutIv + TAILLE_IV);
            int longueurChiffree = tampon.getShort() & 0xFFFF;
            int maximum = nombreFragments == 0 ? TAILLE_TAG_OCTETS : ConfigurationVideo.TAILLE_MAX_FRAGMENT + TAILLE_TAG_OCTETS;
            int minimum = nombreFragments == 0 ? TAILLE_TAG_OCTETS : TAILLE_TAG_OCTETS + 1;
            if (longueurChiffree < minimum || longueurChiffree > maximum || longueurChiffree != tampon.remaining()) {
                throw new IllegalArgumentException("Longueur chiffree video invalide");
            }
            return new Lecture(appelId, jeton, expediteur, numeroImage, indexFragment, nombreFragments, horodatage,
                    debutIv, tampon.position(), offset + longueur);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Paquet video invalide", e);
        }
    }

    private static byte[] octets(String valeur) {
        Objects.requireNonNull(valeur, "valeur");
        byte[] octets = valeur.getBytes(StandardCharsets.UTF_8);
        if (octets.length == 0 || octets.length > LONGUEUR_MAX_CHAMPS) {
            throw new IllegalArgumentException("Champ video invalide");
        }
        return octets;
    }

    private static void ecrireChaine(DataOutputStream sortie, String valeur) throws IOException {
        byte[] octets = octets(valeur);
        sortie.writeByte(octets.length);
        sortie.write(octets);
    }

    private static String lireChaine(ByteBuffer tampon) {
        if (!tampon.hasRemaining()) {
            throw new IllegalArgumentException("Champ video tronque");
        }
        int longueur = tampon.get() & 0xFF;
        if (longueur == 0 || longueur > LONGUEUR_MAX_CHAMPS || tampon.remaining() < longueur) {
            throw new IllegalArgumentException("Champ video invalide");
        }
        byte[] octets = new byte[longueur];
        tampon.get(octets);
        return new String(octets, StandardCharsets.UTF_8);
    }

    private static SecretKeySpec cleDepuisJeton(String jeton) throws NoSuchAlgorithmException {
        byte[] empreinte = MessageDigest.getInstance("SHA-256").digest(jeton.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(empreinte, "AES");
    }

    private record Lecture(
            String appelId,
            String jeton,
            String expediteur,
            int numeroImage,
            int indexFragment,
            int nombreFragments,
            long horodatage,
            int debutIv,
            int debutChiffre,
            int fin
    ) {
    }
}
