package ma.ensi.messagerie.client.ui;

import java.util.List;

/** Pays proposés à la connexion et mise en forme des numéros. */
public final class Telephone {

    public record Pays(String nom, String indicatif, int chiffres) {
        @Override
        public String toString() {
            return nom + "  " + indicatif;
        }
    }

    public static final List<Pays> PAYS = List.of(
            new Pays("Maroc", "+212", 9),
            new Pays("Algérie", "+213", 9),
            new Pays("Tunisie", "+216", 8),
            new Pays("France", "+33", 9),
            new Pays("Belgique", "+32", 9),
            new Pays("Espagne", "+34", 9),
            new Pays("Sénégal", "+221", 9),
            new Pays("Canada", "+1", 10));

    private Telephone() {}

    /** Renvoie le numéro international (+212612345678), ou null si le nombre de chiffres ne correspond pas au pays. */
    public static String normaliser(Pays pays, String saisie) {
        String chiffres = saisie.replaceAll("\\D", "").replaceFirst("^0+", "");
        return chiffres.length() == pays.chiffres() ? pays.indicatif() + chiffres : null;
    }
}
