package ma.ensi.messagerie.messagerie.modele;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;
//utilisateur de app

public final class Utilisateur implements Serializable {

    private static final long serialVersionUID = 1L;

//ne changent pas apres la creation
    private static final Pattern FORMAT_PSEUDO = Pattern.compile("\\+?[A-Za-z0-9_.-]{3,32}");

    private final String pseudo;
    private String nomAffiche;
    private final Instant dateInscription;

    public Utilisateur(String pseudo, String nomAffiche, Instant dateInscription) {
        this.pseudo = verifierPseudo(pseudo);
        this.nomAffiche = (nomAffiche == null || nomAffiche.isBlank()) ? pseudo : nomAffiche.strip();
        this.dateInscription = Objects.requireNonNull(dateInscription, "dateInscription");
    }

    public Utilisateur(String pseudo, String nomAffiche) {
        this(pseudo, nomAffiche, Instant.now());
    }

    public Utilisateur(String pseudo) {
        this(pseudo, pseudo);
    }


    public static String verifierPseudo(String pseudo) {
        if (pseudo == null || !FORMAT_PSEUDO.matcher(pseudo).matches()) {
            throw new IllegalArgumentException(
                    "Pseudo invalide : '" + pseudo + "' (ex. +212612345678, ou 3 a 32 caracteres : lettres, chiffres, . _ -)");
        }
        return pseudo;
    }

    public String getPseudo() {
        return pseudo;
    }

    public String getNomAffiche() {
        return nomAffiche;
    }

    public void setNomAffiche(String nomAffiche) {
        if (nomAffiche == null || nomAffiche.isBlank()) {
            throw new IllegalArgumentException("Le nom affiche ne peut pas etre vide");
        }
        this.nomAffiche = nomAffiche.strip();
    }

    public Instant getDateInscription() {
        return dateInscription;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Utilisateur autre && pseudo.equals(autre.pseudo);
    }

    @Override
    public int hashCode() {
        return pseudo.hashCode();
    }

    @Override
    public String toString() {
        return nomAffiche.equals(pseudo) ? pseudo : nomAffiche + " (" + pseudo + ")";
    }
}
