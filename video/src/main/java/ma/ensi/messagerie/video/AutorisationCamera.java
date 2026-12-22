package ma.ensi.messagerie.video;

/**
 * La part de l'interface dans l'acces a la camera, comme dans une vraie application d'appel :
 * demander l'autorisation (fenetre « Autoriser l'accès à la caméra ? ») et prevenir quand la webcam ne marche pas.
 * <p>
 * Par defaut, {@link #fenetre()} (fenetres Swing, utilisables dans l'application JavaFX). L'interface peut fournir
 * sa propre version JavaFX. Appelee depuis le thread {@code video-emission}, jamais depuis
 * le thread JavaFX : {@link #demander()} peut donc bloquer en attendant la reponse.
 */
public interface AutorisationCamera {

    /**
     * Demande a l'utilisateur s'il autorise la camera. Appelee avant la premiere ouverture de la webcam ;
     * un « oui » vaut jusqu'a la fermeture de l'application, un « non » coupe la camera de l'appel
     * ({@link SessionVideo#estCameraCoupee()} devient vrai) et on redemande quand l'utilisateur la reactive.
     *
     * @return vrai si l'utilisateur autorise la camera
     */
    boolean demander();

    /**
     * La webcam est absente, deja utilisee par une autre application, ou bloquee par le systeme. La camera de
     * l'appel est coupee ({@link SessionVideo#estCameraCoupee()} devient vrai) et l'autre personne voit
     * « caméra coupée ». {@code raison} est un message a montrer tel quel. Ne doit pas bloquer.
     */
    default void cameraIndisponible(String raison) {
    }

    /** Les fenetres Swing « Autoriser l'accès à la caméra ? » et « Caméra indisponible ». */
    static AutorisationCamera fenetre() {
        return new FenetreAutorisationCamera();
    }

    /** Toujours oui, sans fenetre : pour les tests. */
    static AutorisationCamera toujours() {
        return () -> true;
    }
}
