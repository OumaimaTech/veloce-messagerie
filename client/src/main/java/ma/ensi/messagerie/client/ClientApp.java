package ma.ensi.messagerie.client;

import javafx.application.Application;
import javafx.stage.Stage;
import ma.ensi.messagerie.client.integration.FacadeReseau;
import ma.ensi.messagerie.client.ui.CapturesEcrans;
import ma.ensi.messagerie.client.ui.Emojis;
import ma.ensi.messagerie.client.ui.MockFacade;
import ma.ensi.messagerie.client.ui.Navigation;
import ma.ensi.messagerie.client.ui.composant.SaisieMessage;

import java.io.File;
import java.util.List;

public class ClientApp extends Application {

    private Navigation navigation;

    @Override
    public void start(Stage stage) {
        List<String> args = getParameters().getRaw();
        if (args.size() >= 2 && args.get(0).equals("--captures")) {
            new CapturesEcrans(new File(args.get(1))).lancer();
            return;
        }
        Emojis.preparer(SaisieMessage.EMOJIS);
        navigation = new Navigation(stage, args.contains("--demo") ? new MockFacade() : new FacadeReseau());
        stage.setTitle(Boolean.getBoolean("veloce.microCoupe") ? "Veloce · Micro coupé au départ" : "Veloce");
        stage.getIcons().add(ma.ensi.messagerie.client.ui.Textures.icone());
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        navigation.allerConnexion();
        stage.show();
    }

    @Override
    public void stop() {
        if (navigation != null) navigation.quitter();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
