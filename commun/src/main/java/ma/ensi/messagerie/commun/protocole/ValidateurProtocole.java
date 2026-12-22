package ma.ensi.messagerie.commun.protocole;

import java.util.Locale;
import java.util.regex.Pattern;

public final class ValidateurProtocole {

    public static final int LONGUEUR_MIN_NOM_UTILISATEUR = 3;
    public static final int LONGUEUR_MAX_NOM_UTILISATEUR = 32;
    public static final int LONGUEUR_MIN_MOT_DE_PASSE = 8;
    public static final int LONGUEUR_MAX_MOT_DE_PASSE = 128;
    public static final int LONGUEUR_MAX_NOM_COMPLET = 80;
    public static final int LONGUEUR_MAX_APPEL_ID = 64;
    public static final int LONGUEUR_CODE_SMS = 6;

    private static final Pattern FORMAT_NOM_UTILISATEUR = Pattern.compile("^[A-Za-z0-9._-]{3,32}$");
    private static final Pattern FORMAT_APPEL_ID = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");
    private static final Pattern FORMAT_TELEPHONE_E164 = Pattern.compile("^\\+[1-9][0-9]{7,14}$");
    private static final Pattern FORMAT_TELEPHONE_LOCAL = Pattern.compile("^0[0-9]{9}$");
    private static final Pattern FORMAT_CODE_SMS = Pattern.compile("^[0-9]{6}$");

    private ValidateurProtocole() {
    }

    public static String normaliserNomUtilisateur(String nomUtilisateur) {
        if (nomUtilisateur == null) {
            throw new IllegalArgumentException("Le nom d'utilisateur est obligatoire");
        }
        return nomUtilisateur.trim().toLowerCase(Locale.ROOT);
    }

    public static void validerNomUtilisateur(String nomUtilisateur) {
        if (nomUtilisateur == null || !FORMAT_NOM_UTILISATEUR.matcher(nomUtilisateur).matches()) {
            throw new IllegalArgumentException(
                    "Le nom d'utilisateur doit contenir entre 3 et 32 caracteres parmi lettres, chiffres, point, tiret et underscore");
        }
    }

    public static String validerNomComplet(String nomComplet) {
        if (nomComplet == null) {
            throw new IllegalArgumentException("Le nom complet est obligatoire");
        }
        String valeur = nomComplet.trim();
        if (valeur.isEmpty() || valeur.length() > LONGUEUR_MAX_NOM_COMPLET) {
            throw new IllegalArgumentException("Le nom complet doit contenir entre 1 et 80 caracteres");
        }
        for (int i = 0; i < valeur.length(); i++) {
            if (Character.isISOControl(valeur.charAt(i))) {
                throw new IllegalArgumentException("Le nom complet contient des caracteres interdits");
            }
        }
        return valeur;
    }

    public static void validerMotDePasse(String motDePasse) {
        if (motDePasse == null
                || motDePasse.length() < LONGUEUR_MIN_MOT_DE_PASSE
                || motDePasse.length() > LONGUEUR_MAX_MOT_DE_PASSE) {
            throw new IllegalArgumentException("Le mot de passe doit contenir entre 8 et 128 caracteres");
        }
        if (motDePasse.isBlank()) {
            throw new IllegalArgumentException("Le mot de passe ne peut pas etre compose uniquement d'espaces");
        }
    }

    public static void validerContenu(String contenu) {
        if (contenu == null || contenu.isBlank()) {
            throw new IllegalArgumentException("Le contenu du message est obligatoire");
        }
        if (contenu.length() > ConstantesProtocole.TAILLE_MAX_CONTENU) {
            throw new IllegalArgumentException("Le message depasse la taille maximale de 4000 caracteres");
        }
    }

    public static void validerPort(int port) {
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Le port doit etre compris entre 1 et 65535");
        }
    }

    public static void validerAdresse(String adresse) {
        if (adresse == null || adresse.isBlank() || adresse.length() > 253
                || adresse.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("L'adresse du serveur est invalide");
        }
    }

    public static String normaliserTelephone(String telephone) {
        if (telephone == null) {
            throw new IllegalArgumentException("Le numero de telephone est obligatoire");
        }
        StringBuilder nettoye = new StringBuilder();
        for (int i = 0; i < telephone.length(); i++) {
            char caractere = telephone.charAt(i);
            if (caractere == ' ' || caractere == '-' || caractere == '.' || caractere == '(' || caractere == ')') {
                continue;
            }
            nettoye.append(caractere);
        }
        String valeur = nettoye.toString();
        if (valeur.isEmpty()) {
            throw new IllegalArgumentException("Le numero de telephone est obligatoire");
        }
        if (valeur.startsWith("00")) {
            valeur = "+" + valeur.substring(2);
        } else if (FORMAT_TELEPHONE_LOCAL.matcher(valeur).matches()) {
            valeur = "+212" + valeur.substring(1);
        }
        if (!FORMAT_TELEPHONE_E164.matcher(valeur).matches()) {
            throw new IllegalArgumentException("Le numero de telephone doit etre au format international E.164");
        }
        return valeur;
    }

    public static void validerTelephone(String telephone) {
        normaliserTelephone(telephone);
    }

    public static String normaliserCodeSms(String codeSms) {
        if (codeSms == null) {
            throw new IllegalArgumentException("Le code SMS est obligatoire");
        }
        String valeur = codeSms.trim();
        if (!FORMAT_CODE_SMS.matcher(valeur).matches()) {
            throw new IllegalArgumentException("Le code SMS doit contenir 6 chiffres");
        }
        return valeur;
    }

    public static void validerCodeSms(String codeSms) {
        normaliserCodeSms(codeSms);
    }

    public static void validerIdentifiantAppel(String appelId) {
        if (appelId == null || appelId.isBlank() || appelId.length() > LONGUEUR_MAX_APPEL_ID
                || !FORMAT_APPEL_ID.matcher(appelId).matches()) {
            throw new IllegalArgumentException("L'identifiant d'appel est invalide");
        }
    }

    public static void validerSignal(DonneesSignalAppel signal) {
        if (signal == null) {
            throw new IllegalArgumentException("Le signal d'appel est obligatoire");
        }
        if (signal.type() == null) {
            throw new IllegalArgumentException("Le type de signal est obligatoire");
        }
        validerIdentifiantAppel(signal.appelId());
        String appelant = normaliserNomUtilisateur(signal.appelant());
        validerNomUtilisateur(appelant);
        String destinataire = normaliserNomUtilisateur(signal.destinataire());
        validerNomUtilisateur(destinataire);
        if (appelant.equals(destinataire)) {
            throw new IllegalArgumentException("Le destinataire du signal doit etre different de l'appelant");
        }
    }
}
