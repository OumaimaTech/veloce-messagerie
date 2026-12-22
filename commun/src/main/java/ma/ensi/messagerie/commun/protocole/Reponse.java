package ma.ensi.messagerie.commun.protocole;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record Reponse(
        long id,
        TypeReponse type,
        boolean succes,
        CodeErreur codeErreur,
        String message,
        UtilisateurConnecte utilisateur,
        DonneesMessage donneesMessage,
        DonneesSignalAppel signal,
        List<UtilisateurConnecte> connectes,
        long horodatageServeur,
        long idMessage,
        String sessionId,
        String jetonAudio,
        int portAudio,
        String jetonVideo,
        int portVideo,
        List<DonneesMessage> messages,
        List<ResumeConversation> conversations,
        DonneesFichier fichier
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public Reponse {
        Objects.requireNonNull(type, "type");
        message = message == null ? "" : message;
        connectes = connectes == null ? null : new ArrayList<>(connectes);
        jetonAudio = jetonAudio == null ? "" : jetonAudio;
        jetonVideo = jetonVideo == null ? "" : jetonVideo;
        messages = messages == null ? null : new ArrayList<>(messages);
        conversations = conversations == null ? null : new ArrayList<>(conversations);
    }

    private Reponse(long id, TypeReponse type, boolean succes, CodeErreur codeErreur, String message,
                    UtilisateurConnecte utilisateur, DonneesMessage donneesMessage, DonneesSignalAppel signal,
                    List<UtilisateurConnecte> connectes, long horodatageServeur, long idMessage, String sessionId,
                    String jetonAudio, int portAudio, String jetonVideo, int portVideo) {
        this(id, type, succes, codeErreur, message, utilisateur, donneesMessage, signal, connectes, horodatageServeur,
                idMessage, sessionId, jetonAudio, portAudio, jetonVideo, portVideo, null, null, null);
    }

    public static Reponse succesHistorique(long id, List<DonneesMessage> messages) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "", null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0, messages, null, null);
    }

    public static Reponse succesConversations(long id, List<ResumeConversation> conversations) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "", null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0, null, conversations, null);
    }

    public static Reponse succesFichier(long id, DonneesFichier fichier) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "", null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0, null, null, fichier);
    }

    /** Réactions ou épinglage : le message complet remplace celui que le client affiche. */
    public static Reponse messageModifie(DonneesMessage message) {
        return new Reponse(0L, TypeReponse.MESSAGE_MODIFIE, true, null, "", null, message, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse conversationModifiee(ResumeConversation conversation) {
        return new Reponse(0L, TypeReponse.CONVERSATION_MODIFIEE, true, null, "", null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0, null, List.of(conversation), null);
    }

    /** Groupe supprimé, ou dont l'utilisateur ne fait plus partie. */
    public static Reponse conversationSupprimee(String conversation) {
        return new Reponse(0L, TypeReponse.CONVERSATION_SUPPRIMEE, true, null, conversation, null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse succes(long id, String message) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, message, null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse succesUtilisateur(long id, UtilisateurConnecte utilisateur, String message) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, message, utilisateur, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse succesMessage(long id, DonneesMessage donneesMessage) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "Message transmis", null, donneesMessage, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse succesConnexion(long id, UtilisateurConnecte utilisateur,
                                          List<UtilisateurConnecte> connectes, String sessionId) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "Connexion reussie", utilisateur, null, null, connectes,
                System.currentTimeMillis(), 0L, sessionId, "", 0, null, 0);
    }

    public static Reponse succesListe(long id, List<UtilisateurConnecte> connectes) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "", null, null, null, connectes,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse succesSignal(long id) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "Signal transmis", null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse succesAudio(long id, String jetonAudio, int portAudio) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "Canal audio prepare", null, null, null, null,
                System.currentTimeMillis(), 0L, null, jetonAudio, portAudio, null, 0);
    }

    public static Reponse succesVideo(long id, String jetonVideo, int portVideo) {
        return new Reponse(id, TypeReponse.SUCCES, true, null, "Canal video prepare", null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, jetonVideo, portVideo);
    }

    public static Reponse pong(long id, long horodatage) {
        return new Reponse(id, TypeReponse.PONG, true, null, "", null, null, null, null, horodatage, 0L, null, "", 0,
                null, 0);
    }

    public static Reponse erreur(long id, CodeErreur code) {
        return erreur(id, code, code == null ? CodeErreur.ERREUR_INTERNE.getLibelle() : code.getLibelle());
    }

    public static Reponse erreur(long id, CodeErreur code, String message) {
        CodeErreur effectif = code == null ? CodeErreur.ERREUR_INTERNE : code;
        return new Reponse(id, TypeReponse.ERREUR, false, effectif,
                message == null || message.isBlank() ? effectif.getLibelle() : message, null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse messageRecu(DonneesMessage donneesMessage) {
        return new Reponse(0L, TypeReponse.MESSAGE_RECU, true, null, "", null, donneesMessage, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse accuseLivraison(long idMessage) {
        return new Reponse(0L, TypeReponse.ACCUSE_LIVRAISON, true, null, "", null, null, null, null,
                System.currentTimeMillis(), idMessage, null, "", 0, null, 0);
    }

    public static Reponse accuseLecture(long idMessage) {
        return new Reponse(0L, TypeReponse.ACCUSE_LECTURE, true, null, "", null, null, null, null,
                System.currentTimeMillis(), idMessage, null, "", 0, null, 0);
    }

    public static Reponse messageSupprime(long idMessage) {
        return new Reponse(0L, TypeReponse.MESSAGE_SUPPRIME, true, null, "", null, null, null, null,
                System.currentTimeMillis(), idMessage, null, "", 0, null, 0);
    }

    public static Reponse listeConnectes(List<UtilisateurConnecte> connectes) {
        return new Reponse(0L, TypeReponse.LISTE_CONNECTES, true, null, "", null, null, null, connectes,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse signalAppel(DonneesSignalAppel signal) {
        return new Reponse(0L, TypeReponse.SIGNAL_APPEL, true, null, "", null, null, signal, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    public static Reponse sessionRemplacee() {
        return new Reponse(0L, TypeReponse.SESSION_REMPLACEE, false, CodeErreur.SESSION_REMPLACEE,
                CodeErreur.SESSION_REMPLACEE.getLibelle(), null, null, null, null, System.currentTimeMillis(), 0L, null,
                "", 0, null, 0);
    }

    public static Reponse notificationErreur(CodeErreur code, String message) {
        CodeErreur effectif = code == null ? CodeErreur.ERREUR_INTERNE : code;
        return new Reponse(0L, TypeReponse.ERREUR, false, effectif,
                message == null || message.isBlank() ? effectif.getLibelle() : message, null, null, null, null,
                System.currentTimeMillis(), 0L, null, "", 0, null, 0);
    }

    @Override
    public List<UtilisateurConnecte> connectes() {
        return connectes == null ? null : List.copyOf(connectes);
    }
}
