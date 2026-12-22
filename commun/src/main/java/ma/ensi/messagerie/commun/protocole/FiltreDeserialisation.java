package ma.ensi.messagerie.commun.protocole;

import java.io.ObjectInputFilter;
import java.util.Set;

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
        return information -> {
            if (information.depth() > ConstantesProtocole.PROFONDEUR_MAX_DESERIALISATION
                    || information.references() > ConstantesProtocole.REFERENCES_MAX_DESERIALISATION
                    || information.arrayLength() > ConstantesProtocole.LONGUEUR_MAX_TABLEAU_DESERIALISATION) {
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
}
