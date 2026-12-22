package ma.ensi.messagerie.client.ui;

import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.FacadeClient;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import ma.ensi.messagerie.client.ui.controleur.AppelControleur;
import ma.ensi.messagerie.client.ui.controleur.AppelEntrantControleur;
import ma.ensi.messagerie.client.ui.controleur.ConnexionControleur;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.Discussion;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.client.ui.controleur.PrincipalControleur;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Charge les écrans FXML, passe d'un écran à l'autre et ouvre les fenêtres d'appel. */
public class Navigation {

    public static final double LARGEUR = 1100;
    public static final double HAUTEUR = 700;

    public record Vue<T>(Parent racine, T controleur) {}

    private final Stage stage;
    private final FacadeClient service;
    private final RelaisEvenements relais = new RelaisEvenements();
    private final Map<String, String> annuaire = new HashMap<>();
    /** Photos de profil reçues, et leurs versions rondes par taille. */
    private final Map<String, Image> photos = new HashMap<>();
    private final Map<String, Image> photosRondes = new HashMap<>();
    private Object controleurCourant;
    private Contact moi;
    private String hote = System.getProperty("veloce.hote", "localhost");
    private int port = Integer.getInteger("veloce.port", 5000);
    private Stage fenetreAppel;
    private Stage fenetreEntrant;
    private final NotificationBureau notifications;

    public Navigation(Stage stage, FacadeClient service) {
        this.stage = stage;
        this.service = service;
        notifications = new NotificationBureau(stage);
        service.setListener(relais);
        relais.abonner(new EcouteurFacade() {
            @Override
            public void onAppelEntrant(InfoAppel appel) {
                ouvrirAppelEntrant(appel);
                notifications.montrer(avatar(appel.appelant(), 88), nomDe(appel.appelant()), appel.video() ? "Appel vidéo entrant" : "Appel audio entrant",
                        Duration.seconds(20), () -> {
                            if (fenetreEntrant != null) fenetreEntrant.toFront();
                        });
            }

            @Override
            public void onAppelTermine(String appelId) {
                notifications.fermer();
            }

            @Override
            public void onMessageRecu(MessageChat m) {
                String conversation = m.conversation(moi.nomUtilisateur());
                String titre = nomDe(m.expediteur());
                if (MessageChat.estGroupe(conversation)) titre += " · " + nomDe(conversation);
                notifications.montrer(avatar(m.expediteur(), 88), titre, m.resume(), Duration.seconds(6), () -> {
                    if (controleurCourant instanceof PrincipalControleur p) p.ouvrir(conversation);
                });
            }

            @Override
            public void onListeUtilisateurs(List<Contact> utilisateurs) {
                utilisateurs.forEach(c -> annuaire.put(c.nomUtilisateur(), c.nomComplet()));
            }

            @Override
            public void onDiscussion(Discussion d) {
                if (d.groupe() != null) {
                    d.groupe().membres().forEach(m -> annuaire.put(m.nomUtilisateur(), m.nomComplet()));
                }
            }

            @Override
            public void onPhoto(String nomUtilisateur, byte[] octets) {
                photosRondes.keySet().removeIf(cle -> cle.startsWith(nomUtilisateur + "@"));
                Image photo = octets.length == 0 ? null : new Image(new ByteArrayInputStream(octets));
                if (photo == null || photo.isError()) photos.remove(nomUtilisateur);
                else photos.put(nomUtilisateur, photo);
            }

            @Override
            public void onDeconnexion(String raison) {
                fermerAppel();
                if (fenetreEntrant != null) fenetreEntrant.close();
                allerConnexion();
                if (controleurCourant instanceof ConnexionControleur c) c.montrerRaison(raison);
            }

            @Override
            public void onConnexionReussie(Contact moi) {
                annuaire.put(moi.nomUtilisateur(), moi.nomComplet());
            }
        });
    }

    /** Nom complet d'un utilisateur, ou son identifiant s'il est inconnu. */
    public String nomDe(String nomUtilisateur) {
        return annuaire.getOrDefault(nomUtilisateur, nomUtilisateur);
    }

    /** Photo de profil si l'utilisateur en a une, sinon ses initiales. */
    public Image avatar(String nomUtilisateur, int taille) {
        Image photo = photos.get(nomUtilisateur);
        if (photo == null) return Textures.avatar(nomDe(nomUtilisateur), taille);
        return photosRondes.computeIfAbsent(nomUtilisateur + "@" + taille, k -> Textures.rond(photo, taille));
    }

    public void definirServeur(String hote, int port) {
        this.hote = hote;
        this.port = port;
    }

    public String hote() { return hote; }
    public int port() { return port; }
    public boolean enAppel() { return fenetreAppel != null || fenetreEntrant != null; }
    public FacadeClient service() { return service; }
    public RelaisEvenements relais() { return relais; }
    public Contact moi() { return moi; }
    public Stage stage() { return stage; }
    public Object controleurCourant() { return controleurCourant; }

    public <T> Vue<T> charger(String nom) {
        FXMLLoader loader = new FXMLLoader(Navigation.class.getResource("fxml/" + nom + ".fxml"));
        loader.setControllerFactory(type -> {
            try {
                return type.getConstructor(Navigation.class).newInstance(this);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Contrôleur introuvable : " + type, e);
            }
        });
        try {
            Parent racine = loader.load();
            return new Vue<>(racine, loader.getController());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Scene scene(Parent racine, double largeur, double hauteur) {
        Scene s = new Scene(racine, largeur, hauteur);
        s.getStylesheets().add(Navigation.class.getResource("css/style.css").toExternalForm());
        return s;
    }

    public void allerConnexion() {
        moi = null;
        photos.clear();
        photosRondes.clear();
        notifications.fermer();
        afficher(charger("connexion"));
    }

    public void allerPrincipal(Contact moi) {
        this.moi = moi;
        afficher(charger("principal"));
        notifications.preparer();
    }

    private void afficher(Vue<?> vue) {
        if (controleurCourant instanceof EcouteurFacade ancien) relais.desabonner(ancien);
        controleurCourant = vue.controleur();
        if (controleurCourant instanceof EcouteurFacade nouveau) relais.abonner(nouveau);
        if (stage.getScene() == null) {
            stage.setScene(scene(vue.racine(), LARGEUR, HAUTEUR));
        } else {
            stage.getScene().setRoot(vue.racine());
        }
    }

    public void ouvrirAppelEntrant(InfoAppel appel) {
        if (fenetreAppel != null || fenetreEntrant != null) {
            service.refuserAppel(appel.id());
            return;
        }
        Vue<AppelEntrantControleur> vue = charger("appel-entrant");
        Stage s = new Stage(StageStyle.UTILITY);
        s.initOwner(stage);
        s.initModality(Modality.WINDOW_MODAL);
        s.setTitle("Appel entrant · Veloce");
        s.getIcons().add(Textures.icone());
        s.setResizable(false);
        s.setScene(scene(vue.racine(), 400, 540));
        vue.controleur().preparer(appel, s);
        relais.abonner(vue.controleur());
        s.setOnHidden(e -> {
            relais.desabonner(vue.controleur());
            vue.controleur().arreter();
            fenetreEntrant = null;
        });
        fenetreEntrant = s;
        s.show();
    }

    public void ouvrirAppel(InfoAppel appel, boolean sortant) {
        if (fenetreAppel != null) return;
        Vue<AppelControleur> vue = charger("appel");
        Stage s = new Stage();
        s.initOwner(stage);
        s.setTitle("Appel avec " + nomDe(appel.autre(moi.nomUtilisateur())) + " · Veloce");
        s.getIcons().add(Textures.icone());
        s.setScene(scene(vue.racine(), 920, 620));
        vue.controleur().preparer(appel, sortant);
        relais.abonner(vue.controleur());
        s.setOnCloseRequest(e -> vue.controleur().raccrocher());
        s.setOnHidden(e -> {
            relais.desabonner(vue.controleur());
            vue.controleur().arreter();
            fenetreAppel = null;
        });
        fenetreAppel = s;
        s.show();
    }

    public void fermerAppel() {
        if (fenetreAppel != null) fenetreAppel.close();
    }

    public void quitter() {
        fermerAppel();
        if (fenetreEntrant != null) fenetreEntrant.close();
        service.close();
    }
}
