package ma.ensi.messagerie.client.ui.controleur;

import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import ma.ensi.messagerie.client.ui.MockFacade;
import ma.ensi.messagerie.client.ui.Navigation;
import ma.ensi.messagerie.client.ui.Telephone;
import ma.ensi.messagerie.client.ui.Textures;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.Contact;

/** Connexion par téléphone et mot de passe, et inscription par prénom et nom. */
public class ConnexionControleur implements EcouteurFacade {

    private final Navigation nav;

    @FXML private StackPane racine;
    @FXML private StackPane voletMarque;
    @FXML private ImageView logo;
    @FXML private ImageView illustration;

    @FXML private VBox etapeConnexion;
    @FXML private ComboBox<Telephone.Pays> choixPaysConnexion;
    @FXML private TextField champIdentifiant;
    @FXML private PasswordField champMotDePasse;
    @FXML private Label erreurConnexion;
    @FXML private Button boutonConnexion;
    @FXML private ProgressIndicator attenteConnexion;

    @FXML private VBox etapeInscription;
    @FXML private TextField champPrenom;
    @FXML private TextField champNom;
    @FXML private ComboBox<Telephone.Pays> choixPaysInscription;
    @FXML private TextField champTelephone;
    @FXML private PasswordField champNouveauMotDePasse;
    @FXML private PasswordField champConfirmation;
    @FXML private Label erreurInscription;
    @FXML private Button boutonInscription;
    @FXML private ProgressIndicator attenteInscription;

    @FXML private VBox zoneServeur;
    @FXML private Hyperlink lienServeur;
    @FXML private HBox reglagesServeur;
    @FXML private TextField champHote;
    @FXML private TextField champPort;
    @FXML private Label mentionDemo;

    public ConnexionControleur(Navigation nav) {
        this.nav = nav;
    }

    @FXML
    private void initialize() {
        Textures.fondCiel(racine);
        Textures.fondMotifClair(voletMarque);
        logo.setImage(Textures.icone());
        illustration.setImage(Textures.illustrationConnexion());
        for (Node n : new Node[]{etapeConnexion, etapeInscription, attenteConnexion, attenteInscription}) {
            n.managedProperty().bind(n.visibleProperty());
        }

        preparerTelephone(choixPaysConnexion, champIdentifiant);
        preparerTelephone(choixPaysInscription, champTelephone);
        effacerErreurSiModifie(erreurConnexion, champIdentifiant, champMotDePasse);
        effacerErreurSiModifie(erreurInscription, champPrenom, champNom, champTelephone,
                champNouveauMotDePasse, champConfirmation);
        champHote.textProperty().addListener((o, a, n) -> majLienServeur());
        champPort.textProperty().addListener((o, a, n) -> majLienServeur());
        champHote.setText(nav.hote());
        champPort.setText(String.valueOf(nav.port()));

        mentionDemo.setVisible(nav.service() instanceof MockFacade);
        afficher(etapeConnexion);
        Platform.runLater(champIdentifiant::requestFocus);
    }

    private static void preparerTelephone(ComboBox<Telephone.Pays> pays, TextField numero) {
        pays.getItems().setAll(Telephone.PAYS);
        pays.getSelectionModel().selectFirst();
        numero.setTextFormatter(new TextFormatter<String>(c ->
                c.getControlNewText().matches("[\\d ]{0,16}") ? c : null));
    }

    private static void effacerErreurSiModifie(Label erreur, TextField... champs) {
        for (TextField champ : champs) champ.textProperty().addListener((o, a, n) -> cacher(erreur));
    }

    @FXML
    private void seConnecter() {
        String numero = lireTelephone(choixPaysConnexion, champIdentifiant, erreurConnexion);
        if (numero == null) return;
        String motDePasse = champMotDePasse.getText();
        if (motDePasse.isEmpty()) {
            montrer(erreurConnexion, "Saisis ton mot de passe.");
            return;
        }
        if (!lireServeur(erreurConnexion)) return;
        attendre(boutonConnexion, attenteConnexion, true);
        nav.service().seConnecter(nav.hote(), nav.port(), numero, motDePasse);
    }

    @FXML
    private void inscrire() {
        String prenom = champPrenom.getText().trim();
        String nom = champNom.getText().trim();
        String motDePasse = champNouveauMotDePasse.getText();
        if (prenom.isEmpty() || nom.isEmpty()) {
            montrer(erreurInscription, "Saisis ton prénom et ton nom.");
            return;
        }
        if (prenom.length() > 35 || nom.length() > 35) {
            montrer(erreurInscription, "Prénom et nom : 35 caractères maximum chacun.");
            return;
        }
        String telephone = lireTelephone(choixPaysInscription, champTelephone, erreurInscription);
        if (telephone == null) return;
        if (motDePasse.length() < 8 || motDePasse.isBlank()) {
            montrer(erreurInscription, "Le mot de passe doit contenir au moins 8 caractères.");
            return;
        }
        if (!motDePasse.equals(champConfirmation.getText())) {
            montrer(erreurInscription, "Les deux mots de passe sont différents.");
            return;
        }
        if (!lireServeur(erreurInscription)) return;
        attendre(boutonInscription, attenteInscription, true);
        nav.service().inscrire(nav.hote(), nav.port(), prenom, nom, telephone, motDePasse);
    }

    private String lireTelephone(ComboBox<Telephone.Pays> choix, TextField champ, Label erreur) {
        Telephone.Pays pays = choix.getValue();
        String numero = Telephone.normaliser(pays, champ.getText());
        if (numero == null) {
            montrer(erreur, "Un numéro " + pays.nom() + " compte " + pays.chiffres()
                    + " chiffres, sans le 0 du début.");
        }
        return numero;
    }

    private boolean lireServeur(Label erreur) {
        String hote = champHote.getText().trim();
        String port = champPort.getText().trim();
        if (hote.isEmpty() || !port.matches("\\d{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535) {
            montrer(erreur, "Adresse du serveur invalide. Exemple : localhost et 5000.");
            return false;
        }
        nav.definirServeur(hote, Integer.parseInt(port));
        return true;
    }

    @Override
    public void onConnexionReussie(Contact moi) {
        nav.allerPrincipal(moi);
    }

    @Override
    public void onConnexionEchouee(String raison) {
        if (etapeInscription.isVisible()) {
            attendre(boutonInscription, attenteInscription, false);
            montrer(erreurInscription, raison);
        } else {
            attendre(boutonConnexion, attenteConnexion, false);
            montrer(erreurConnexion, raison);
        }
    }

    /** Explique à l'utilisateur pourquoi il est revenu à la connexion. */
    public void montrerRaison(String raison) {
        montrer(erreurConnexion, raison);
    }

    @FXML
    private void allerConnexion() {
        afficher(etapeConnexion);
        champIdentifiant.requestFocus();
    }

    @FXML
    private void allerInscription() {
        afficher(etapeInscription);
        champPrenom.requestFocus();
    }

    @FXML
    private void basculerServeur() {
        boolean ouvrir = !reglagesServeur.isVisible();
        reglagesServeur.setVisible(ouvrir);
        reglagesServeur.setManaged(ouvrir);
    }

    private void majLienServeur() {
        lienServeur.setText("Serveur : " + champHote.getText().trim() + ":" + champPort.getText().trim());
    }

    private void afficher(VBox etape) {
        etapeConnexion.setVisible(etape == etapeConnexion);
        etapeInscription.setVisible(etape == etapeInscription);
        FadeTransition f = new FadeTransition(Duration.millis(220), etape);
        f.setFromValue(0);
        f.setToValue(1);
        f.play();
    }

    private static void attendre(Button bouton, ProgressIndicator p, boolean oui) {
        bouton.setDisable(oui);
        p.setVisible(oui);
    }

    private static void montrer(Label l, String texte) {
        l.setText(texte);
        l.setVisible(true);
        l.setManaged(true);
    }

    private static void cacher(Label l) {
        l.setVisible(false);
        l.setManaged(false);
    }

    /** Utilisés par les captures d'écran. */
    public void demoConnexion(String numero, String motDePasse) {
        champIdentifiant.setText(numero);
        champMotDePasse.setText(motDePasse);
    }

    public void demoInscription(String prenom, String nom, String numero, String motDePasse) {
        allerInscription();
        champPrenom.setText(prenom);
        champNom.setText(nom);
        champTelephone.setText(numero);
        champNouveauMotDePasse.setText(motDePasse);
        champConfirmation.setText(motDePasse);
    }

    public void demoInscrire() { inscrire(); }
}
