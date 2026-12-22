package ma.ensi.messagerie.client.ui.controleur;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.util.Duration;
import ma.ensi.messagerie.client.ui.MockFacade;
import ma.ensi.messagerie.client.ui.Navigation;
import ma.ensi.messagerie.client.ui.Textures;
import ma.ensi.messagerie.client.ui.composant.BulleMessage;
import ma.ensi.messagerie.client.ui.composant.CelluleContact;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class PrincipalControleur implements EcouteurFacade {

    private final Navigation nav;
    private final ObservableList<Contact> contacts = FXCollections.observableArrayList();
    private final FilteredList<Contact> contactsFiltres = new FilteredList<>(contacts);
    private final Map<String, List<MessageChat>> conversations = new HashMap<>();
    private final Map<String, Integer> nonLus = new HashMap<>();
    private final Map<String, BulleMessage> bulles = new HashMap<>();
    private Contact courant;
    private final Set<String> ecrivent = new HashSet<>();
    private final Map<String, PauseTransition> finsEcriture = new HashMap<>();
    private HBox bulleEcriture;
    private Timeline pointsEcriture;
    private long derniereEcriture;

    private static final long INTERVALLE_ECRITURE_MS = 3_000;
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    @FXML private StackPane racine;
    @FXML private ImageView avatarMoi;
    @FXML private Label nomMoi;
    @FXML private TextField recherche;
    @FXML private Label compteur;
    @FXML private ListView<Contact> listeContacts;
    @FXML private Hyperlink lienSimuler;
    @FXML private StackPane zoneCentre;
    @FXML private VBox vide;
    @FXML private ImageView illustrationVide;
    @FXML private BorderPane chat;
    @FXML private ImageView avatarContact;
    @FXML private Label nomContact;
    @FXML private Label presenceContact;
    @FXML private ScrollPane defilement;
    @FXML private VBox messages;
    @FXML private TextField champMessage;
    @FXML private Label information;
    private PauseTransition finInformation;

    public PrincipalControleur(Navigation nav) {
        this.nav = nav;
    }

    @FXML
    private void initialize() {
        Contact moi = nav.moi();
        avatarMoi.setImage(Textures.avatar(moi.nomComplet(), 88));
        nomMoi.setText(moi.nomComplet());
        Textures.fondCiel(racine);

        listeContacts.setItems(contactsFiltres);
        listeContacts.setCellFactory(l -> new CelluleContact(
                n -> nonLus.getOrDefault(n, 0), this::apercu, ecrivent::contains, this::heureDernier));
        illustrationVide.setImage(Textures.illustrationAccueil());
        listeContacts.getSelectionModel().selectedItemProperty().addListener((o, a, c) -> {
            if (c != null) ouvrir(c);
        });
        recherche.textProperty().addListener((o, a, texte) -> {
            String t = texte.toLowerCase().trim();
            contactsFiltres.setPredicate(c -> t.isEmpty() || c.nomComplet().toLowerCase().contains(t));
        });
        messages.heightProperty().addListener((o, a, n) -> defilement.setVvalue(1.0));

        champMessage.textProperty().addListener((o, a, texte) -> signalerEcriture(texte));

        boolean demo = nav.service() instanceof MockFacade;
        lienSimuler.setVisible(demo);
        lienSimuler.setManaged(demo);
    }

    @Override
    public void onListeUtilisateurs(List<Contact> utilisateurs) {
        String selection = courant == null ? null : courant.nomUtilisateur();
        List<Contact> tries = utilisateurs.stream()
                .filter(c -> !c.nomUtilisateur().equals(nav.moi().nomUtilisateur()))
                .sorted(Comparator.comparing((Contact c) -> !c.enLigne()).thenComparing(Contact::nomComplet))
                .toList();
        contacts.setAll(tries);
        long enLigne = tries.stream().filter(Contact::enLigne).count();
        compteur.setText(enLigne + " en ligne sur " + tries.size());
        if (selection != null) {
            tries.stream().filter(c -> c.nomUtilisateur().equals(selection)).findFirst().ifPresent(c -> {
                courant = c;
                listeContacts.getSelectionModel().select(c);
                majPresence();
            });
        }
    }

    @Override
    public void onMessageRecu(MessageChat m) {
        String autre = autre(m);
        finEcriture(autre);
        conversations.computeIfAbsent(autre, k -> new ArrayList<>()).add(m);
        if (courant != null && courant.nomUtilisateur().equals(autre)) {
            ajouterBulle(m);
            marquerLus(autre);
        } else {
            nonLus.merge(autre, 1, Integer::sum);
        }
        listeContacts.refresh();
    }

    private void marquerLus(String contact) {
        conversations.getOrDefault(contact, new ArrayList<>()).replaceAll(m -> {
            if (!m.expediteur().equals(contact) || m.statut() == MessageChat.Statut.LU) return m;
            nav.service().marquerLu(m.id());
            return m.avecStatut(MessageChat.Statut.LU);
        });
    }

    @Override
    public void onInformation(String texte) {
        information.setText(texte);
        information.setVisible(true);
        if (finInformation == null) {
            finInformation = new PauseTransition(Duration.seconds(6));
            finInformation.setOnFinished(e -> information.setVisible(false));
        }
        finInformation.playFromStart();
    }

    @Override
    public void onMessageConfirme(String idLocal, MessageChat m) {
        List<MessageChat> liste = conversations.get(m.destinataire());
        if (liste == null) return;
        boolean dejaDansHistorique = liste.stream().anyMatch(x -> x.id().equals(m.id()));
        if (dejaDansHistorique) {
            liste.removeIf(x -> x.id().equals(idLocal));
            if (estOuverte(m.destinataire())) afficherConversation();
        } else {
            liste.replaceAll(x -> x.id().equals(idLocal) ? m : x);
            BulleMessage b = bulles.remove(idLocal);
            if (b != null) {
                b.setStatut(m.statut());
                bulles.put(m.id(), b);
            }
        }
        listeContacts.refresh();
    }

    /** L'historique complète la conversation sans effacer ce qui est arrivé depuis l'ouverture de la session. */
    @Override
    public void onHistorique(String contact, List<MessageChat> anciens) {
        Map<String, MessageChat> parId = new HashMap<>();
        conversations.getOrDefault(contact, List.of()).forEach(m -> parId.put(m.id(), m));
        anciens.forEach(m -> parId.putIfAbsent(m.id(), m));
        List<MessageChat> tout = new ArrayList<>(parId.values());
        tout.sort(Comparator.comparing(MessageChat::date));
        conversations.put(contact, tout);
        if (estOuverte(contact)) {
            afficherConversation();
            marquerLus(contact);
        }
        listeContacts.refresh();
    }

    private boolean estOuverte(String contact) {
        return courant != null && courant.nomUtilisateur().equals(contact);
    }

    private void signalerEcriture(String texte) {
        long maintenant = System.currentTimeMillis();
        if (courant == null || texte.isBlank() || maintenant - derniereEcriture < INTERVALLE_ECRITURE_MS) return;
        derniereEcriture = maintenant;
        nav.service().signalerEcriture(courant.nomUtilisateur());
    }

    @Override
    public void onStatutMessage(String messageId, MessageChat.Statut statut) {
        for (List<MessageChat> liste : conversations.values()) {
            liste.replaceAll(m -> m.id().equals(messageId) ? m.avecStatut(statut) : m);
        }
        BulleMessage b = bulles.get(messageId);
        if (b != null) b.setStatut(statut);
        listeContacts.refresh();
    }

    public void ouvrir(Contact c) {
        courant = c;
        nonLus.remove(c.nomUtilisateur());
        listeContacts.refresh();
        vide.setVisible(false);
        chat.setVisible(true);
        avatarContact.setImage(Textures.avatar(c.nomComplet(), 80));
        nomContact.setText(c.nomComplet());
        afficherConversation();
        marquerLus(c.nomUtilisateur());
        nav.service().chargerHistorique(c.nomUtilisateur());
        champMessage.requestFocus();
    }

    private void afficherConversation() {
        cacherBulleEcriture();
        messages.getChildren().clear();
        bulles.clear();
        conversations.getOrDefault(courant.nomUtilisateur(), List.of()).forEach(this::ajouterBulle);
        majPresence();
    }

    /** Utilisé par les captures d'écran. */
    public void ouvrir(String nomUtilisateur) {
        contacts.stream().filter(c -> c.nomUtilisateur().equals(nomUtilisateur)).findFirst()
                .ifPresent(c -> listeContacts.getSelectionModel().select(c));
    }

    /** Utilisé par les captures d'écran. */
    public void ecrire(String texte) {
        champMessage.setText(texte);
        envoyer();
    }

    @FXML
    private void envoyer() {
        String texte = champMessage.getText().trim();
        if (texte.isEmpty() || courant == null) return;
        MessageChat m = nav.service().envoyerMessage(courant.nomUtilisateur(), texte);
        conversations.computeIfAbsent(courant.nomUtilisateur(), k -> new ArrayList<>()).add(m);
        ajouterBulle(m);
        champMessage.clear();
        listeContacts.refresh();
    }

    @FXML
    private void appelAudio() {
        appeler(false);
    }

    @FXML
    private void appelVideo() {
        appeler(true);
    }

    private void appeler(boolean video) {
        if (courant == null || nav.enAppel()) return;
        if (!courant.enLigne()) {
            onInformation(courant.nomComplet() + " est hors ligne.");
            return;
        }
        InfoAppel a = nav.service().lancerAppel(courant.nomUtilisateur(), video);
        nav.ouvrirAppel(a, true);
    }

    @FXML
    private void simulerAppel() {
        if (nav.service() instanceof MockFacade mock) mock.simulerAppelEntrant();
    }

    @FXML
    private void deconnecter() {
        nav.service().deconnecter();
        nav.allerConnexion();
    }

    private void ajouterBulle(MessageChat m) {
        boolean deMoi = m.expediteur().equals(nav.moi().nomUtilisateur());
        BulleMessage precedente = null;
        for (int i = messages.getChildren().size() - 1; i >= 0 && precedente == null; i--) {
            if (messages.getChildren().get(i) instanceof BulleMessage b) precedente = b;
        }
        boolean nouveauJour = precedente == null || !jourDe(precedente.message()).equals(jourDe(m));
        if (nouveauJour) {
            Label jour = new Label(libelleJour(jourDe(m)));
            jour.getStyleClass().add("separateur-date");
            HBox ligne = new HBox(jour);
            ligne.setAlignment(Pos.CENTER);
            ligne.setPadding(new javafx.geometry.Insets(0, 0, 8, 0));
            messages.getChildren().add(positionFin(), ligne);
        }
        boolean debutSerie = nouveauJour
                || !precedente.message().expediteur().equals(m.expediteur());
        BulleMessage b = new BulleMessage(m, deMoi, debutSerie);
        bulles.put(m.id(), b);
        messages.getChildren().add(positionFin(), b);
    }

    /** Juste avant les points « en train d'écrire », s'ils sont affichés. */
    private int positionFin() {
        int i = messages.getChildren().indexOf(bulleEcriture);
        return i >= 0 ? i : messages.getChildren().size();
    }

    private static LocalDate jourDe(MessageChat m) {
        return LocalDate.ofInstant(m.date(), ZoneId.systemDefault());
    }

    private static String libelleJour(LocalDate jour) {
        LocalDate aujourdhui = LocalDate.now();
        if (jour.equals(aujourdhui)) return "AUJOURD'HUI";
        if (jour.equals(aujourdhui.minusDays(1))) return "HIER";
        return JOUR.format(jour).toUpperCase(Locale.FRENCH);
    }

    @Override
    public void onEcriture(String contact) {
        ecrivent.add(contact);
        finsEcriture.computeIfAbsent(contact, k -> {
            PauseTransition p = new PauseTransition(Duration.seconds(5));
            p.setOnFinished(e -> finEcriture(k));
            return p;
        }).playFromStart();
        listeContacts.refresh();
        if (courant != null && courant.nomUtilisateur().equals(contact)) {
            majPresence();
            montrerBulleEcriture();
        }
    }

    private void finEcriture(String contact) {
        if (!ecrivent.remove(contact)) return;
        PauseTransition p = finsEcriture.get(contact);
        if (p != null) p.stop();
        listeContacts.refresh();
        if (courant != null && courant.nomUtilisateur().equals(contact)) {
            majPresence();
            cacherBulleEcriture();
        }
    }

    private void majPresence() {
        if (courant == null) return;
        boolean ecrit = ecrivent.contains(courant.nomUtilisateur());
        presenceContact.setText(ecrit ? "en train d'écrire…" : courant.enLigne() ? "en ligne" : "hors ligne");
        presenceContact.getStyleClass().remove("presence-ecrit");
        if (ecrit) presenceContact.getStyleClass().add("presence-ecrit");
        if (ecrit) montrerBulleEcriture();
    }

    /** Une bulle blanche avec trois points qui s'allument l'un après l'autre. */
    private void montrerBulleEcriture() {
        if (bulleEcriture == null) {
            Circle[] points = new Circle[3];
            HBox contenu = new HBox(4);
            for (int i = 0; i < 3; i++) {
                points[i] = new Circle(3.5);
                points[i].getStyleClass().add("point-ecriture");
                contenu.getChildren().add(points[i]);
            }
            contenu.getStyleClass().addAll("bulle", "bulle-autre", "debut-autre", "bulle-ecriture");
            contenu.setAlignment(Pos.CENTER);
            Region decalage = new Region();
            decalage.setMinWidth(8);
            bulleEcriture = new HBox(decalage, contenu);
            bulleEcriture.setPadding(new javafx.geometry.Insets(6, 0, 0, 0));
            pointsEcriture = new Timeline();
            for (int i = 0; i < 3; i++) {
                double t = i * 180;
                pointsEcriture.getKeyFrames().addAll(
                        new KeyFrame(Duration.millis(t), new KeyValue(points[i].opacityProperty(), 0.3)),
                        new KeyFrame(Duration.millis(t + 180), new KeyValue(points[i].opacityProperty(), 1)),
                        new KeyFrame(Duration.millis(t + 360), new KeyValue(points[i].opacityProperty(), 0.3)));
            }
            pointsEcriture.getKeyFrames().add(new KeyFrame(Duration.millis(900)));
            pointsEcriture.setCycleCount(Timeline.INDEFINITE);
        }
        if (!messages.getChildren().contains(bulleEcriture)) messages.getChildren().add(bulleEcriture);
        pointsEcriture.play();
    }

    private void cacherBulleEcriture() {
        if (bulleEcriture == null) return;
        pointsEcriture.stop();
        messages.getChildren().remove(bulleEcriture);
    }

    private String heureDernier(String nomUtilisateur) {
        List<MessageChat> liste = conversations.get(nomUtilisateur);
        return liste == null || liste.isEmpty() ? "" : HEURE.format(liste.get(liste.size() - 1).date());
    }

    private String autre(MessageChat m) {
        return m.expediteur().equals(nav.moi().nomUtilisateur()) ? m.destinataire() : m.expediteur();
    }

    private String apercu(String nomUtilisateur) {
        List<MessageChat> liste = conversations.get(nomUtilisateur);
        if (liste == null || liste.isEmpty()) return null;
        MessageChat dernier = liste.get(liste.size() - 1);
        String prefixe = !dernier.expediteur().equals(nav.moi().nomUtilisateur()) ? "" : switch (dernier.statut()) {
            case ENVOYE -> "✓ ";
            case LIVRE, LU -> "✓✓ ";
            case ECHEC -> "Non envoyé : ";
        };
        return prefixe + dernier.texte();
    }
}
