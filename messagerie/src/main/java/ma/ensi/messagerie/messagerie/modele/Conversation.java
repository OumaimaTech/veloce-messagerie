package ma.ensi.messagerie.messagerie.modele;

import java.io.Serializable;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;


public final class Conversation implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String PREFIXE_PRIVEE = "prive:";
    public static final String PREFIXE_GROUPE = "groupe:";
    public static final int LONGUEUR_NOM_MAX = 50;

    private final String id;
    private final TypeConversation type;
    private String nom;
    private final String createur;
    private final Instant dateCreation;
    private final Set<String> membres = new LinkedHashSet<>();

    public Conversation(String id, TypeConversation type, String nom, String createur,
                        Instant dateCreation, Set<String> membres) {
        this.id = Objects.requireNonNull(id, "id");
        this.type = Objects.requireNonNull(type, "type");
        this.createur = Utilisateur.verifierPseudo(createur);
        this.dateCreation = Objects.requireNonNull(dateCreation, "dateCreation");
        for (String m : membres) {
            this.membres.add(Utilisateur.verifierPseudo(m));
        }
        if (type == TypeConversation.GROUPE) {
            this.nom = verifierNom(nom);
            this.membres.add(createur);
        } else {
            this.nom = null;
            if (this.membres.size() != 2) {
                throw new IllegalArgumentException("Une conversation privee a exactement 2 membres");
            }
        }
    }


    public static Conversation privee(String a, String b) {
        if (Utilisateur.verifierPseudo(a).equals(Utilisateur.verifierPseudo(b))) {
            throw new IllegalArgumentException("Impossible de discuter avec soi-meme");
        }
        Set<String> deux = new LinkedHashSet<>();
        deux.add(a);
        deux.add(b);
        return new Conversation(idPrivee(a, b), TypeConversation.PRIVEE, null, a, Instant.now(), deux);
    }
//creation du groupe
    public static Conversation groupe(String nom, String createur, Set<String> membres) {
        return new Conversation(PREFIXE_GROUPE + UUID.randomUUID(), TypeConversation.GROUPE,
                nom, createur, Instant.now(), membres);
    }

    public static String idPrivee(String a, String b) {
        return a.compareTo(b) <= 0 ? PREFIXE_PRIVEE + a + ":" + b : PREFIXE_PRIVEE + b + ":" + a;
    }
//verification du nom
    public static String verifierNom(String nom) {
        if (nom == null || nom.isBlank()) {
            throw new IllegalArgumentException("Le nom du groupe ne peut pas etre vide");
        }
        String propre = nom.strip();
        if (propre.length() > LONGUEUR_NOM_MAX) {
            throw new IllegalArgumentException("Nom de groupe trop long (max " + LONGUEUR_NOM_MAX + ")");
        }
        return propre;
    }

    public String getId() {
        return id;
    }

    public TypeConversation getType() {
        return type;
    }

    public boolean estGroupe() {
        return type == TypeConversation.GROUPE;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        if (!estGroupe()) {
            throw new IllegalStateException("Une conversation privee n'a pas de nom");
        }
        this.nom = verifierNom(nom);
    }

    public String titrePour(String pseudo) {
        if (estGroupe()) {
            return nom;
        }
        return membres.stream().filter(m -> !m.equals(pseudo)).findFirst().orElse(pseudo);
    }


    public String getCreateur() {
        return createur;
    }

    public boolean estAdministrateur(String pseudo) {
        return createur.equals(pseudo);
    }

    public Instant getDateCreation() {
        return dateCreation;
    }

    public Set<String> getMembres() {
        return Collections.unmodifiableSet(membres);
    }

    public boolean estMembre(String pseudo) {
        return membres.contains(pseudo);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Conversation autre && id.equals(autre.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return (estGroupe() ? "Groupe '" + nom + "'" : "Privee") + " " + membres;
    }
}
