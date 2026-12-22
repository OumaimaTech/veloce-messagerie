package ma.ensi.messagerie.client;

/** Point d'entrée du .jar : JavaFX refuse de démarrer depuis un jar si main() est dans une sous-classe d'Application. */
public final class Launcher {

    private Launcher() {}

    public static void main(String[] args) {
        ClientApp.main(args);
    }
}
