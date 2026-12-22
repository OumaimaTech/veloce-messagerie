package ma.ensi.messagerie.commun.media;

public record CanalMedia(String hote, int port, String jeton, String appelId,
                         String utilisateur, String destinataire) {
    @Override public String toString() { return "CanalMedia[" + appelId + "]"; }
}
