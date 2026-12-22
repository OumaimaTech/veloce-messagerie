package ma.ensi.messagerie.commun.protocole;

import java.io.ObjectInputFilter;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class FiltreDeserialisation {

    private static final String PAQUET_PROTOCOLE = "ma.ensi.messagerie.commun.protocole.";
    private static final Set<String> CLASSES_JAVA_AUTORISEES = Set.of(
            "java.lang.String",
            "java.lang.Long",
            "java.lang.Integer",
            "java.lang.Short",
            "java.lang.Byte",
            "java.lang.Boolean",
            "java.lang.Character",
            "java.lang.Float",
            "java.lang.Double",
            "java.lang.Number",
            "java.lang.Enum",
            "java.util.ArrayList"
    );

    private FiltreDeserialisation() {
    }

    public static ObjectInputFilter creer() {
        return creer(() -> false);
    }

    /** @param fichiersAutorises vrai quand l'interlocuteur est connu : les gros tableaux d'octets sont alors acceptés */
    public static ObjectInputFilter creer(BooleanSupplier fichiersAutorises) {
        long[] referencesAvant = {0L};
        return information -> {
            // Java compte les références depuis l'ouverture de la connexion : la limite vaut pour chaque objet reçu.
            if (information.depth() <= 1) {
                referencesAvant[0] = information.references();
            }
            if (information.depth() > ConstantesProtocole.PROFONDEUR_MAX_DESERIALISATION
                    || information.references() - referencesAvant[0] > ConstantesProtocole.REFERENCES_MAX_DESERIALISATION
                    || information.arrayLength() > longueurMax(information.serialClass(), fichiersAutorises)) {
                return ObjectInputFilter.Status.REJECTED;
            }
            Class<?> classe = information.serialClass();
            if (classe == null) {
                return ObjectInputFilter.Status.UNDECIDED;
            }
            if (classe.isPrimitive()) {
                return ObjectInputFilter.Status.ALLOWED;
            }
            if (classe.isArray()) {
                Class<?> composant = classe.getComponentType();
                if (composant.isPrimitive() || composant == String.class || composant == Object.class
                        || composant.getName().startsWith(PAQUET_PROTOCOLE)) {
                    return ObjectInputFilter.Status.ALLOWED;
                }
                return ObjectInputFilter.Status.REJECTED;
            }
            String nom = classe.getName();
            if (nom.startsWith(PAQUET_PROTOCOLE) || CLASSES_JAVA_AUTORISEES.contains(nom)) {
                return ObjectInputFilter.Status.ALLOWED;
            }
            return ObjectInputFilter.Status.REJECTED;
        };
    }

    private static int longueurMax(Class<?> classe, BooleanSupplier fichiersAutorises) {
        return classe == byte[].class && fichiersAutorises.getAsBoolean()
                ? ConstantesProtocole.TAILLE_MAX_FICHIER
                : ConstantesProtocole.LONGUEUR_MAX_TABLEAU_DESERIALISATION;
    }
}
