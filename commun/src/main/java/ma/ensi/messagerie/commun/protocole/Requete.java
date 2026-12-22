package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

public record Requete(
        long id,
        TypeRequete type,
        String nomUtilisateur,
        String nomComplet,
        String motDePasse,
        String telephone,
        String codeSms,
        String destinataire,
        String contenu,
        long idMessage,
        DonneesSignalAppel signal,
        String prenom,
        String nom,
        Commande commande
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public Requete {
        Objects.requireNonNull(type, "type");
        nomUtilisateur = nomUtilisateur == null ? "" : nomUtilisateur;
        nomComplet = nomComplet == null ? "" : nomComplet;
        motDePasse = motDePasse == null ? "" : motDePasse;
        telephone = telephone == null ? "" : telephone;
        codeSms = codeSms == null ? "" : codeSms;
        destinataire = destinataire == null ? "" : destinataire;
        contenu = contenu == null ? "" : contenu;
        prenom = prenom == null ? "" : prenom;
        nom = nom == null ? "" : nom;
    }

    private Requete(long id, TypeRequete type, String nomUtilisateur, String nomComplet, String motDePasse,
                    String telephone, String codeSms, String destinataire, String contenu, long idMessage,
                    DonneesSignalAppel signal) {
        this(id, type, nomUtilisateur, nomComplet, motDePasse, telephone, codeSms, destinataire, contenu, idMessage,
                signal, "", "", null);
    }

    /** Inscription par prénom et nom : le serveur choisit lui-même le nom d'utilisateur. */
    public static Requete creationCompte(long id, String prenom, String nom, String motDePasse, String telephone) {
        return new Requete(id, TypeRequete.INSCRIPTION, "", "", motDePasse, telephone, "", "", "", 0L, null,
                prenom, nom, null);
    }

    public static Requete commande(long id, Commande commande) {
        return new Requete(id, TypeRequete.COMMANDE, "", "", "", "", "", "", "", 0L, null, "", "", commande);
    }

    public static Requete inscription(long id, String nomComplet, String nomUtilisateur, String motDePasse) {
        return inscription(id, nomComplet, nomUtilisateur, motDePasse, "");
    }

    public static Requete inscription(long id, String nomComplet, String nomUtilisateur, String motDePasse,
                                      String telephone) {
        return new Requete(id, TypeRequete.INSCRIPTION, nomUtilisateur, nomComplet, motDePasse, telephone, "",
                "", "", 0L, null);
    }

    public static Requete connexion(long id, String nomUtilisateur, String motDePasse) {
        return new Requete(id, TypeRequete.CONNEXION, nomUtilisateur, "", motDePasse, "", "", "", "", 0L, null);
    }

    public static Requete connexionTelephone(long id, String telephone, String motDePasse) {
        return new Requete(id, TypeRequete.CONNEXION_TELEPHONE, "", "", motDePasse, telephone, "", "", "", 0L, null);
    }

    public static Requete demanderCodeSms(long id, String telephone) {
        return new Requete(id, TypeRequete.DEMANDER_CODE_SMS, "", "", "", telephone, "", "", "", 0L, null);
    }

    public static Requete connexionSms(long id, String telephone, String codeSms) {
        return new Requete(id, TypeRequete.CONNEXION_SMS, "", "", "", telephone, codeSms, "", "", 0L, null);
    }

    public static Requete verifierTelephone(long id, String telephone, String codeSms) {
        return new Requete(id, TypeRequete.VERIFIER_TELEPHONE, "", "", "", telephone, codeSms, "", "", 0L, null);
    }

    public static Requete deconnexion(long id) {
        return new Requete(id, TypeRequete.DECONNEXION, "", "", "", "", "", "", "", 0L, null);
    }

    public static Requete envoyerMessage(long id, String destinataire, String contenu) {
        return new Requete(id, TypeRequete.ENVOYER_MESSAGE, "", "", "", "", "", destinataire, contenu, 0L, null);
    }

    public static Requete marquerLu(long id, long idMessage) {
        return new Requete(id, TypeRequete.MARQUER_LU, "", "", "", "", "", "", "", idMessage, null);
    }

    /** Supprime un message pour les deux participants ; seul son expéditeur peut le demander. */
    public static Requete supprimerMessage(long id, long idMessage) {
        return new Requete(id, TypeRequete.SUPPRIMER_MESSAGE, "", "", "", "", "", "", "", idMessage, null);
    }

    /** Supprime un message pour le demandeur seulement. */
    public static Requete masquerMessage(long id, long idMessage) {
        return new Requete(id, TypeRequete.MASQUER_MESSAGE, "", "", "", "", "", "", "", idMessage, null);
    }

    public static Requete marquerConversationLue(long id, String contact) {
        return new Requete(id, TypeRequete.MARQUER_CONVERSATION_LUE, "", "", "", "", "", contact, "", 0L, null);
    }

    public static Requete listeConversations(long id) {
        return new Requete(id, TypeRequete.LISTE_CONVERSATIONS, "", "", "", "", "", "", "", 0L, null);
    }

    /** @param avantId id du plus ancien message déjà affiché, 0 pour les derniers messages */
    public static Requete historique(long id, String contact, long avantId) {
        return new Requete(id, TypeRequete.HISTORIQUE, "", "", "", "", "", contact, "", avantId, null);
    }

    public static Requete listeConnectes(long id) {
        return new Requete(id, TypeRequete.LISTE_CONNECTES, "", "", "", "", "", "", "", 0L, null);
    }

    public static Requete signalAppel(long id, DonneesSignalAppel signal) {
        return new Requete(id, TypeRequete.SIGNAL_APPEL, "", "", "", "", "",
                signal == null ? "" : signal.destinataire(), "", 0L, signal);
    }

    public static Requete preparerAudio(long id, String destinataire, String appelId) {
        return new Requete(id, TypeRequete.PREPARER_AUDIO, "", "", "", "", "", destinataire, appelId, 0L, null);
    }

    public static Requete preparerVideo(long id, String destinataire, String appelId) {
        return new Requete(id, TypeRequete.PREPARER_VIDEO, "", "", "", "", "", destinataire, appelId, 0L, null);
    }

    public static Requete ping(long id) {
        return new Requete(id, TypeRequete.PING, "", "", "", "", "", "", "", 0L, null);
    }
}
