package ma.ensi.messagerie.client.facade;

import java.awt.image.BufferedImage;
import java.util.List;

/** Ce que le service signale aux écrans, depuis ses propres threads. */
public interface EcouteurFacade {

    default void onConnexionReussie(Contact moi) {}

    default void onConnexionEchouee(String raison) {}

    default void onDeconnexion(String raison) {}

    /** Message pour l'utilisateur qui n'interrompt pas la session. */
    default void onInformation(String texte) {}

    default void onListeUtilisateurs(List<Contact> utilisateurs) {}

    default void onMessageRecu(MessageChat message) {}

    /** Le serveur a enregistré le message : son identifiant définitif remplace l'identifiant local. */
    default void onMessageConfirme(String idLocal, MessageChat message) {}

    /** Anciens messages d'une conversation, du plus ancien au plus récent. */
    default void onHistorique(String contact, List<MessageChat> messages) {}

    default void onEcriture(String contact) {}

    default void onStatutMessage(String messageId, MessageChat.Statut statut) {}

    default void onAppelEntrant(InfoAppel appel) {}

    default void onAppelAccepte(InfoAppel appel) {}

    default void onAppelRefuse(InfoAppel appel) {}

    default void onAppelTermine(String appelId) {}

    default void onImageVideoDistante(String appelId, BufferedImage image) {}

    default void onImageVideoLocale(BufferedImage image) {}
}
