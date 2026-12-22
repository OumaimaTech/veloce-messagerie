package ma.ensi.messagerie.commun.protocole;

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

public final class CodecPaquetAudio {

    private static final int MAGIE = 0x4D534741;
    private static final int VERSION = 1;
    private static final int TAILLE_IV = 12;
    private static final int TAILLE_TAG_BITS = 128;
    private static final int TAILLE_TAG_OCTETS = TAILLE_TAG_BITS / 8;
    private static final int LONGUEUR_MAX_CHAMPS = 128;
    private static final SecureRandom ALEATOIRE = new SecureRandom();

    private CodecPaquetAudio() {
    }

    public static byte[] encoder(PaquetAudio paquet) {
        Objects.requireNonNull(paquet, "paquet");
        try {
            ByteArrayOutputStream octetsEntete = new ByteArrayOutputStream();
            DataOutputStream entete = new DataOutputStream(octetsEntete);
            entete.writeInt(MAGIE);
            entete.writeByte(VERSION);
            ecrireChaine(entete, paquet.appelId());
            ecrireChaine(entete, paquet.jeton());
            ecrireChaine(entete, paquet.expediteur());
            entete.writeLong(paquet.sequence());
            entete.writeLong(paquet.horodatage());
            entete.flush();
            byte[] aad = octetsEntete.toByteArray();

            byte[] iv = new byte[TAILLE_IV];
            ALEATOIRE.nextBytes(iv);
            Cipher chiffreur = Cipher.getInstance("AES/GCM/NoPadding");
            chiffreur.init(Cipher.ENCRYPT_MODE, cleDepuisJeton(paquet.jeton()), new GCMParameterSpec(TAILLE_TAG_BITS, iv));
            chiffreur.updateAAD(aad);
            byte[] chiffre = chiffreur.doFinal(paquet.donnees());

            ByteArrayOutputStream sortie = new ByteArrayOutputStream(aad.length + TAILLE_IV + 2 + chiffre.length);
            DataOutputStream flux = new DataOutputStream(sortie);
            flux.write(aad);
            flux.write(iv);
            flux.writeShort(chiffre.length);
            flux.write(chiffre);
            flux.flush();
            return sortie.toByteArray();
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Chiffrement audio impossible", e);
        }
    }

    public static EntetePaquetAudio lireEntete(byte[] paquet) {
        Objects.requireNonNull(paquet, "paquet");
        return lireEntete(paquet, 0, paquet.length);
    }

    public static EntetePaquetAudio lireEntete(byte[] paquet, int offset, int longueur) {
        Lecture lecture = analyserEntete(paquet, offset, longueur, true);
        return new EntetePaquetAudio(lecture.appelId(), lecture.jeton(), lecture.expediteur());
    }

    public static PaquetAudio decoder(byte[] paquet) {
        return decoder(paquet, 0, paquet.length);
    }

    public static PaquetAudio decoder(byte[] paquet, int offset, int longueur) {
        Objects.requireNonNull(paquet, "paquet");
        Lecture lecture = analyserEntete(paquet, offset, longueur, true);
        try {
            ByteBuffer tampon = ByteBuffer.wrap(paquet, lecture.debutChiffre(), lecture.fin() - lecture.debutChiffre());
            if (tampon.remaining() < TAILLE_IV + 2 + TAILLE_TAG_OCTETS) {
                throw new IllegalArgumentException("Paquet audio tronque");
            }
            byte[] iv = new byte[TAILLE_IV];
            tampon.get(iv);
            int longueurChiffree = tampon.getShort() & 0xFFFF;
            if (longueurChiffree < TAILLE_TAG_OCTETS
                    || longueurChiffree > ConstantesProtocole.TAILLE_MAX_DONNEES_AUDIO + TAILLE_TAG_OCTETS
                    || longueurChiffree != tampon.remaining()) {
                throw new IllegalArgumentException("Longueur chiffree audio invalide");
            }
            byte[] chiffre = new byte[longueurChiffree];
            tampon.get(chiffre);
            byte[] aad = Arrays.copyOfRange(paquet, offset, lecture.debutChiffre());
            Cipher dechiffreur = Cipher.getInstance("AES/GCM/NoPadding");
            dechiffreur.init(Cipher.DECRYPT_MODE, cleDepuisJeton(lecture.jeton()), new GCMParameterSpec(TAILLE_TAG_BITS, iv));
            dechiffreur.updateAAD(aad);
            byte[] clair = dechiffreur.doFinal(chiffre);
            return new PaquetAudio(lecture.appelId(), lecture.expediteur(), lecture.jeton(), lecture.sequence(),
                    lecture.horodatage(), clair);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Paquet audio non authentifie", e);
        }
    }

    private static Lecture analyserEntete(byte[] paquet, int offset, int longueur, boolean verifierSuite) {
        if (paquet == null || offset < 0 || longueur <= 0 || offset + longueur > paquet.length
                || longueur > ConstantesProtocole.TAILLE_MAX_PAQUET_AUDIO) {
            throw new IllegalArgumentException("Paquet audio invalide");
        }
        ByteBuffer tampon = ByteBuffer.wrap(paquet, offset, longueur);
        try {
            if (tampon.remaining() < 5 || tampon.getInt() != MAGIE || tampon.get() != VERSION) {
                throw new IllegalArgumentException("En-tete audio invalide");
            }
            String appelId = lireChaine(tampon);
            String jeton = lireChaine(tampon);
            String expediteur = lireChaine(tampon);
            if (tampon.remaining() < 16 + TAILLE_IV + 2 + TAILLE_TAG_OCTETS) {
                throw new IllegalArgumentException("Paquet audio tronque");
            }
            long sequence = tampon.getLong();
            long horodatage = tampon.getLong();
            int debutChiffre = tampon.position();
            if (verifierSuite) {
                int positionApresIv = tampon.position() + TAILLE_IV;
                if (positionApresIv + 2 > offset + longueur) {
                    throw new IllegalArgumentException("Paquet audio tronque");
                }
                int longueurChiffree = ((paquet[positionApresIv] & 0xFF) << 8) | (paquet[positionApresIv + 1] & 0xFF);
                int restant = offset + longueur - (positionApresIv + 2);
                if (longueurChiffree != restant) {
                    throw new IllegalArgumentException("Paquet audio mal forme");
                }
            }
            return new Lecture(appelId, jeton, expediteur, sequence, horodatage, debutChiffre, offset + longueur);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Paquet audio invalide", e);
        }
    }

    private static void ecrireChaine(DataOutputStream sortie, String valeur) throws IOException {
        Objects.requireNonNull(valeur, "valeur");
        byte[] octets = valeur.getBytes(StandardCharsets.UTF_8);
        if (octets.length == 0 || octets.length > LONGUEUR_MAX_CHAMPS) {
            throw new IllegalArgumentException("Champ audio invalide");
        }
        sortie.writeByte(octets.length);
        sortie.write(octets);
    }

    private static String lireChaine(ByteBuffer tampon) {
        if (!tampon.hasRemaining()) {
            throw new IllegalArgumentException("Champ audio tronque");
        }
        int longueur = tampon.get() & 0xFF;
        if (longueur == 0 || longueur > LONGUEUR_MAX_CHAMPS || tampon.remaining() < longueur) {
            throw new IllegalArgumentException("Champ audio invalide");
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
            long sequence,
            long horodatage,
            int debutChiffre,
            int fin
    ) {
    }
}
