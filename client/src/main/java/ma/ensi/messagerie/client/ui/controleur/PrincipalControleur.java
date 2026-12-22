package ma.ensi.messagerie.client.ui.controleur;

import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.Discussion;
import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.client.ui.Dialogues;
import ma.ensi.messagerie.client.ui.Emojis;
import ma.ensi.messagerie.client.ui.MessageVocal;
import ma.ensi.messagerie.client.ui.MockFacade;
import ma.ensi.messagerie.client.ui.Navigation;
import ma.ensi.messagerie.client.ui.PhotoProfil;
import ma.ensi.messagerie.client.ui.Textures;
import ma.ensi.messagerie.client.ui.composant.BulleMessage;
import ma.ensi.messagerie.client.ui.composant.CelluleContact;
import ma.ensi.messagerie.client.ui.composant.SaisieMessage;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Écran principal : liste des discussions à gauche, conversation ouverte à droite. */
public class PrincipalControleur implements EcouteurFacade, CelluleContact.Source, BulleMessage.Actions,
        SaisieMessage.Actions {

    private enum Filtre { TOUTES, NON_LUES, GROUPES, CONTACTS, ARCHIVEES }

    private static final long INTERVALLE_ECRITURE_MS = 3_000;
    private static final int FICHIERS_EN_MEMOIRE = 20;
    private static final String[] REACTIONS = {"👍", "❤", "😂", "😮", "😢", "🙏"};
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter JOUR_COURT = DateTimeFormatter.ofPattern("dd/MM");

    private final Navigation nav;
    private final Dialogues dialogues;

    // Liste des discussions ; un groupe y est un contact dont l'identifiant commence par « groupe: ».
    private List<Contact> tousContacts = List.of();
    private final ObservableList<Contact> contacts = FXCollections.observableArrayList();
    private final Map<String, Discussion> discussions = new HashMap<>();
    private Set<String> repertoire = Set.of();
    private final Map<String, Integer> nonLus = new HashMap<>();
    private final Set<String> selection = new HashSet<>();
    private boolean modeSelection;
    private boolean majListe;
    private Filtre filtre = Filtre.TOUTES;

    // Conversation ouverte
    private Contact courant;
    private final Map<String, List<MessageChat>> conversations = new HashMap<>();
    private final Map<String, BulleMessage> bulles = new HashMap<>();
    private final Set<String> masques = new HashSet<>();
    private final Set<String> resteAnciens = new HashSet<>();
    private List<MessageChat> epingles = List.of();
    private int epingleSuivante;
    private boolean garderPosition;
    // Hauteurs en pixels lors du dernier affichage : contenu, partie visible, partie cachée au-dessus.
    private double hauteurConnue;
    private double visibleConnu;
    private double hautConnu;
    private boolean defilementPrevu;
    /** Message à montrer dès que la page d'historique qui le contient est chargée. */
    private String cible;
    /** Derniers fichiers affichés, pour ne pas les redemander au serveur. */
    private final Map<String, CompletableFuture<byte[]>> fichiers = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CompletableFuture<byte[]>> plusAncien) {
            return size() > FICHIERS_EN_MEMOIRE;
        }
    };
    private Button lectureEnCours;

    private final Set<String> ecrivent = new HashSet<>();
    private final Map<String, PauseTransition> finsEcriture = new HashMap<>();
    private HBox bulleEcriture;
    private Timeline pointsEcriture;
    private long derniereEcriture;
    private PauseTransition finInformation;
    private final PauseTransition attenteRecherche = new PauseTransition(Duration.millis(350));

    @FXML private StackPane racine;
    @FXML private ImageView avatarMoi;
    @FXML private Label nomMoi;
    @FXML private Button boutonMenu;
    @FXML private TextField recherche;
    @FXML private HBox filtres;
    @FXML private HBox barreSelection;
    @FXML private Label nombreSelection;
    @FXML private Label compteur;
    @FXML private ListView<Contact> listeContacts;
    @FXML private VBox zoneResultats;
    @FXML private ListView<MessageChat> resultats;
    @FXML private Hyperlink lienSimuler;
    @FXML private VBox vide;
    @FXML private ImageView illustrationVide;
    @FXML private BorderPane chat;
    @FXML private ImageView avatarContact;
    @FXML private Label nomContact;
    @FXML private Label presenceContact;
    @FXML private Button boutonAudio;
    @FXML private Button boutonVideo;
    @FXML private Button boutonDiscussion;
    @FXML private Label bandeauEpingle;
    @FXML private ScrollPane defilement;
    @FXML private VBox messages;
    @FXML private SaisieMessage saisie;
    @FXML private Label information;

    public PrincipalControleur(Navigation nav) {
        this.nav = nav;
        this.dialogues = new Dialogues(nav);
    }

    @FXML
    private void initialize() {
        avatarMoi.setImage(nav.avatar(moi(), 88));
        nomMoi.setText(nav.moi().nomComplet());
        Textures.fondCiel(racine);
        illustrationVide.setImage(Textures.illustrationAccueil());

        listeContacts.setItems(contacts);
        listeContacts.setCellFactory(l -> new CelluleContact(this));
        listeContacts.setPlaceholder(new Label("Aucune discussion ici"));
        listeContacts.getSelectionModel().selectedItemProperty().addListener((o, a, c) -> {
            if (c != null && !majListe && !modeSelection) ouvrir(c);
        });
        creerFiltres();

        resultats.setCellFactory(l -> new Dialogues.CelluleMessage(nav));
        resultats.getSelectionModel().selectedItemProperty().addListener((o, a, m) -> {
            if (m != null) montrerMessage(m);
        });
        afficherResultats(List.of());
        attenteRecherche.setOnFinished(e -> rechercherMessages());
        recherche.textProperty().addListener((o, a, texte) -> {
            actualiserListe();
            attenteRecherche.playFromStart();
        });

        messages.heightProperty().addListener((o, a, n) -> prevoirDefilement());
        defilement.viewportBoundsProperty().addListener((o, a, n) -> prevoirDefilement());
        defilement.vvalueProperty().addListener((o, a, v) -> {
            // Seuls les déplacements de l'utilisateur comptent, pas ceux dus à une nouvelle hauteur.
            if (mesuresAJour()) hautConnu = v.doubleValue() * Math.max(0, hauteurConnue - visibleConnu);
        });
        saisie.setActions(this);
        afficher(barreSelection, false);

        boolean demo = nav.service() instanceof MockFacade;
        lienSimuler.setVisible(demo);
        lienSimuler.setManaged(demo);
    }

    private String moi() {
        return nav.moi().nomUtilisateur();
    }

    private static void afficher(Region r, boolean visible) {
        r.setVisible(visible);
        r.setManaged(visible);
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

    // ---- Liste des discussions ----

    private void creerFiltres() {
        String[] noms = {"Toutes", "Non lues", "Groupes", "Contacts", "Archives"};
        ToggleGroup groupe = new ToggleGroup();
        for (Filtre f : Filtre.values()) {
            ToggleButton b = new ToggleButton(noms[f.ordinal()]);
            b.getStyleClass().add("filtre");
            b.setToggleGroup(groupe);
            b.setSelected(f == filtre);
            b.setOnAction(e -> {
                b.setSelected(true);
                filtre = f;
                actualiserListe();
            });
            filtres.getChildren().add(b);
        }
    }

    @Override
    public void onListeUtilisateurs(List<Contact> utilisateurs) {
        tousContacts = utilisateurs.stream().filter(c -> !c.nomUtilisateur().equals(moi())).toList();
        if (courant != null) {
            trouver(courant.nomUtilisateur()).ifPresent(c -> courant = c);
            majEntete();
        }
        actualiserListe();
    }

    private java.util.Optional<Contact> trouver(String conversation) {
        return tousContacts.stream().filter(c -> c.nomUtilisateur().equals(conversation)).findFirst();
    }

    /** Applique le filtre, la recherche et l'ordre : la discussion la plus récente en premier. */
    private void actualiserListe() {
        List<Contact> visibles = tousContacts.stream().filter(this::estVisible)
                .sorted(Comparator.comparing((Contact c) -> dateDernier(c.nomUtilisateur())).reversed()
                        .thenComparing(c -> !c.enLigne()).thenComparing(Contact::nomComplet))
                .toList();
        if (!visibles.equals(contacts)) {
            majListe = true;
            contacts.setAll(visibles);
            majListe = false;
        }
        selectionnerCourant();
        listeContacts.refresh();
        List<Contact> personnes = tousContacts.stream().filter(c -> !estGroupe(c)).toList();
        compteur.setText(personnes.stream().filter(Contact::enLigne).count() + " en ligne sur " + personnes.size());
    }

    private void selectionnerCourant() {
        majListe = true;
        int i = courant == null || modeSelection ? -1 : contacts.indexOf(courant);
        if (i >= 0) listeContacts.getSelectionModel().select(i);
        else listeContacts.getSelectionModel().clearSelection();
        majListe = false;
    }

    private boolean estVisible(Contact c) {
        String id = c.nomUtilisateur();
        String t = recherche.getText().toLowerCase().strip();
        if (!t.isEmpty()) return c.nomComplet().toLowerCase().contains(t);
        boolean archivee = estArchivee(id);
        return switch (filtre) {
            case TOUTES -> !archivee && (estGroupe(c) || c.enLigne() || repertoire.contains(id) || aDesMessages(id));
            case NON_LUES -> !archivee && (nonLus(id) > 0 || marqueeNonLue(id));
            case GROUPES -> !archivee && estGroupe(c);
            case CONTACTS -> repertoire.contains(id);
            case ARCHIVEES -> archivee;
        };
    }

    private static boolean estGroupe(Contact c) {
        return MessageChat.estGroupe(c.nomUtilisateur());
    }

    private boolean estArchivee(String conversation) {
        Discussion d = discussions.get(conversation);
        return d != null && d.archivee();
    }

    private boolean aDesMessages(String conversation) {
        return !conversations.getOrDefault(conversation, List.of()).isEmpty();
    }

    private Instant dateDernier(String conversation) {
        List<MessageChat> liste = conversations.getOrDefault(conversation, List.of());
        return liste.isEmpty() ? Instant.EPOCH : liste.get(liste.size() - 1).date();
    }

    private void regler(String conversation, boolean archivee, boolean nonLue) {
        Discussion d = discussions.get(conversation);
        Contact c = trouver(conversation).orElse(new Contact(conversation, nav.nomDe(conversation), false));
        discussions.put(conversation, new Discussion(c, archivee, nonLue, d == null ? null : d.groupe()));
    }

    @Override
    public void onDiscussion(Discussion d) {
        discussions.put(d.contact().nomUtilisateur(), d);
        if (estOuverte(d.contact().nomUtilisateur())) majEntete();
        actualiserListe();
    }

    @Override
    public void onDiscussionSupprimee(String conversation) {
        discussions.remove(conversation);
        conversations.remove(conversation);
        nonLus.remove(conversation);
        if (estOuverte(conversation)) {
            onInformation("Tu ne fais plus partie du groupe « " + courant.nomComplet() + " ».");
            fermerDiscussion();
        }
        actualiserListe();
    }

    @Override
    public void onRepertoire(Set<String> noms) {
        repertoire = noms;
        actualiserListe();
    }

    @Override
    public void onPhoto(String nomUtilisateur, byte[] image) {
        // Navigation a déjà remplacé la photo : il suffit de redessiner.
        avatarMoi.setImage(nav.avatar(moi(), 88));
        majEntete();
        listeContacts.refresh();
    }

    @Override
    public int nonLus(String conversation) {
        return nonLus.getOrDefault(conversation, 0);
    }

    @Override
    public boolean marqueeNonLue(String conversation) {
        Discussion d = discussions.get(conversation);
        return d != null && d.nonLue();
    }

    @Override
    public boolean ecrit(String conversation) {
        return ecrivent.contains(conversation);
    }

    @Override
    public Image avatar(String nomUtilisateur, int taille) {
        return nav.avatar(nomUtilisateur, taille);
    }

    @Override
    public String heureDernier(String conversation) {
        if (!aDesMessages(conversation)) return "";
        var date = dateDernier(conversation).atZone(ZoneId.systemDefault());
        return (date.toLocalDate().equals(LocalDate.now()) ? HEURE : JOUR_COURT).format(date);
    }

    @Override
    public String apercu(String conversation) {
        List<MessageChat> liste = conversations.getOrDefault(conversation, List.of());
        if (liste.isEmpty()) return null;
        MessageChat dernier = liste.get(liste.size() - 1);
        String prefixe = "";
        if (dernier.expediteur().equals(moi())) {
            prefixe = switch (dernier.statut()) {
                case ENVOYE -> "✓ ";
                case LIVRE, LU -> "✓✓ ";
                case ECHEC -> "Non envoyé : ";
                case SUPPRIME -> "";
            };
        } else if (MessageChat.estGroupe(conversation) && !dernier.estSupprime()) {
            prefixe = nav.nomDe(dernier.expediteur()).split(" ")[0] + " : ";
        }
        return prefixe + dernier.resume();
    }

    /** Menu d'une ligne de la liste, ou de l'en-tête de la conversation. */
    @Override
    public ContextMenu menu(Contact c) {
        String id = c.nomUtilisateur();
        boolean aLire = nonLus(id) > 0 || marqueeNonLue(id);
        boolean commencee = aDesMessages(id) || estGroupe(c);
        ContextMenu menu = new ContextMenu();
        if (estGroupe(c)) menu.getItems().add(item("Infos du groupe", () -> infosGroupe(id)));
        else if (repertoire.contains(id)) {
            menu.getItems().add(item("Retirer du répertoire", () -> nav.service().retirerContact(id)));
        } else menu.getItems().add(item("Ajouter au répertoire", () -> nav.service().ajouterContact(id)));
        if (commencee) {
            menu.getItems().addAll(
                    item(aLire ? "Marquer comme lue" : "Marquer comme non lue", () -> {
                        if (aLire) marquerLus(id);
                        else marquerNonLue(id);
                    }),
                    item(estArchivee(id) ? "Désarchiver" : "Archiver", () -> archiver(id, !estArchivee(id))));
        }
        menu.getItems().add(item("Sélectionner", () -> {
            activerSelection(true);
            basculerSelection(id);
        }));
        if (commencee) menu.getItems().addAll(new SeparatorMenuItem(),
                danger(item("Supprimer les messages", () -> viderDiscussions(List.of(id)))));
        return menu;
    }

    private static MenuItem item(String texte, Runnable action) {
        MenuItem m = new MenuItem(texte);
        m.setOnAction(e -> action.run());
        return m;
    }

    private static MenuItem danger(MenuItem m) {
        m.getStyleClass().add("menu-danger");
        return m;
    }

    private void archiver(String conversation, boolean archivee) {
        regler(conversation, archivee, marqueeNonLue(conversation));
        nav.service().archiver(conversation, archivee);
        actualiserListe();
    }

    private void marquerNonLue(String conversation) {
        regler(conversation, estArchivee(conversation), true);
        nav.service().marquerNonLue(conversation);
        if (estOuverte(conversation)) fermerDiscussion();
        actualiserListe();
    }

    private void viderDiscussions(List<String> ids) {
        String quoi = ids.size() == 1 ? "de « " + nav.nomDe(ids.get(0)) + " »" : "de " + ids.size() + " discussions";
        if (!dialogues.confirmer("Supprimer les messages", "Tous les messages " + quoi
                + " seront supprimés pour toi. Les autres gardent les leurs.", "Supprimer")) return;
        for (String id : ids) {
            nav.service().viderConversation(id);
            conversations.remove(id);
            resteAnciens.remove(id);
            nonLus.remove(id);
            regler(id, false, false);
            if (estOuverte(id)) fermerDiscussion();
        }
        actualiserListe();
    }

    // ---- Sélection de plusieurs discussions ----

    private void activerSelection(boolean actif) {
        modeSelection = actif;
        selection.clear();
        afficher(barreSelection, actif);
        majSelection();
        selectionnerCourant();
    }

    private void majSelection() {
        nombreSelection.setText(selection.size() + (selection.size() > 1 ? " choisies" : " choisie"));
        listeContacts.refresh();
    }

    @Override
    public boolean modeSelection() {
        return modeSelection;
    }

    @Override
    public boolean estSelectionnee(String conversation) {
        return selection.contains(conversation);
    }

    @Override
    public void basculerSelection(String conversation) {
        if (!selection.remove(conversation)) selection.add(conversation);
        majSelection();
    }

    @FXML
    private void archiverSelection() {
        pourSelection(ids -> {
            boolean archivee = !ids.stream().allMatch(this::estArchivee);
            ids.forEach(id -> archiver(id, archivee));
        });
    }

    @FXML
    private void lireSelection() {
        pourSelection(ids -> ids.forEach(this::marquerLus));
    }

    @FXML
    private void supprimerSelection() {
        pourSelection(this::viderDiscussions);
    }

    /** Une personne à qui on n'a jamais écrit n'a pas de discussion à archiver ni à supprimer. */
    private void pourSelection(java.util.function.Consumer<List<String>> action) {
        List<String> ids = selection.stream()
                .filter(id -> aDesMessages(id) || MessageChat.estGroupe(id)).toList();
        activerSelection(false);
        if (ids.isEmpty()) onInformation("Aucune discussion commencée dans ta sélection.");
        else action.accept(ids);
        actualiserListe();
    }

    @FXML
    private void annulerSelection() {
        activerSelection(false);
    }

    // ---- Recherche dans les messages ----

    private void rechercherMessages() {
        String texte = recherche.getText().strip();
        if (texte.length() < 2) {
            afficherResultats(List.of());
            return;
        }
        nav.service().rechercher(texte).thenAccept(trouves -> Platform.runLater(() -> {
            // Une réponse en retard ne doit pas remplacer celle du texte actuel.
            if (texte.equals(recherche.getText().strip())) afficherResultats(trouves);
        }));
    }

    private void afficherResultats(List<MessageChat> trouves) {
        resultats.getItems().setAll(trouves);
        afficher(zoneResultats, !trouves.isEmpty());
    }

    /** Ouvre la discussion à l'endroit de ce message. */
    private void montrerMessage(MessageChat m) {
        String conversation = m.conversation(moi());
        if (estOuverte(conversation)) {
            allerA(m.id());
            return;
        }
        ouvrir(trouver(conversation).orElse(new Contact(conversation, nav.nomDe(conversation), false)));
        // L'historique demandé par ouvrir() montrera le message en arrivant.
        cible = m.id();
    }

    // ---- Menus de l'utilisateur ----

    @FXML
    private void ouvrirMenu() {
        new ContextMenu(
                item("Nouveau groupe", () -> dialogues.nouveauGroupe(personnes())
                        .ifPresent(g -> nav.service().creerGroupe(g.nom(), g.membres()))),
                item("Ajouter un contact", () -> dialogues.demanderTexte("Ajouter un contact",
                        "Numéro de téléphone", "", "Ajouter").ifPresent(nav.service()::ajouterContact)),
                item("Messages importants", this::ouvrirImportants),
                item("Sélectionner des discussions", () -> activerSelection(true)),
                new SeparatorMenuItem(),
                item("Changer ma photo", this::changerPhoto),
                item("Retirer ma photo", () -> nav.service().changerPhoto(new byte[0]))
        ).show(boutonMenu, Side.BOTTOM, 0, 4);
    }

    /** Le répertoire d'abord, puis les autres personnes connues. */
    private List<Contact> personnes() {
        return tousContacts.stream().filter(c -> !estGroupe(c))
                .sorted(Comparator.comparing((Contact c) -> !repertoire.contains(c.nomUtilisateur()))
                        .thenComparing(Contact::nomComplet)).toList();
    }

    private void ouvrirImportants() {
        nav.service().messagesImportants().thenAccept(liste -> Platform.runLater(() ->
                dialogues.choisirMessage("Messages importants", liste,
                        "Clic droit sur un message, puis « Marquer comme important ».").ifPresent(this::montrerMessage)));
    }

    @FXML
    private void changerPhoto() {
        FileChooser choix = new FileChooser();
        choix.setTitle("Choisir ma photo de profil");
        choix.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg", "*.bmp"));
        File f = choix.showOpenDialog(nav.stage());
        if (f == null) return;
        CompletableFuture.supplyAsync(() -> PhotoProfil.preparer(f)).whenComplete((image, erreur) ->
                Platform.runLater(() -> {
                    if (erreur != null) onInformation("Cette image est illisible.");
                    else nav.service().changerPhoto(image);
                }));
    }

    private void infosGroupe(String id) {
        Discussion d = discussions.get(id);
        if (d != null && d.groupe() != null) dialogues.infosGroupe(d, personnes());
    }

    // ---- Conversation ouverte ----

    private boolean estOuverte(String conversation) {
        return courant != null && courant.nomUtilisateur().equals(conversation);
    }

    public void ouvrir(Contact c) {
        boolean autre = !estOuverte(c.nomUtilisateur());
        courant = c;
        cible = null;
        vide.setVisible(false);
        chat.setVisible(true);
        if (autre) {
            saisie.reinitialiser();
            majEpingles(List.of());
        }
        majEntete();
        allerEnBas();
        afficherConversation();
        marquerLus(c.nomUtilisateur());
        actualiserListe();
        nav.service().chargerHistorique(c.nomUtilisateur());
        chargerEpingles();
        saisie.prendreLeClavier();
    }

    private void fermerDiscussion() {
        saisie.reinitialiser();
        courant = null;
        chat.setVisible(false);
        vide.setVisible(true);
        selectionnerCourant();
    }

    private void majEntete() {
        if (courant == null) return;
        boolean groupe = estGroupe(courant);
        avatarContact.setImage(nav.avatar(courant.nomUtilisateur(), 80));
        nomContact.setText(courant.nomComplet());
        afficher(boutonAudio, !groupe);
        afficher(boutonVideo, !groupe);
        majPresence();
    }

    @FXML
    private void ouvrirMenuDiscussion() {
        if (courant != null) menu(courant).show(boutonDiscussion, Side.BOTTOM, 0, 4);
    }

    @FXML
    private void cliquerEntete() {
        if (courant != null && estGroupe(courant)) infosGroupe(courant.nomUtilisateur());
    }

    private void afficherConversation() {
        cacherBulleEcriture();
        messages.getChildren().clear();
        bulles.clear();
        if (resteAnciens.contains(courant.nomUtilisateur())) messages.getChildren().add(lienPlusAncien());
        conversations.getOrDefault(courant.nomUtilisateur(), List.of()).forEach(this::ajouterBulle);
        majPresence();
    }

    private boolean mesuresAJour() {
        return messages.getHeight() == hauteurConnue
                && defilement.getViewportBounds().getHeight() == visibleConnu;
    }

    private void allerEnBas() {
        hautConnu = Double.MAX_VALUE;
        defilement.setVvalue(1.0);
        prevoirDefilement();
    }

    private void prevoirDefilement() {
        if (defilementPrevu) return;
        defilementPrevu = true;
        // Après la mise en page : ScrollPane ajuste d'abord sa propre position.
        Platform.runLater(this::replacerDefilement);
    }

    /**
     * En bas si l'utilisateur y était déjà ; sinon il garde le message qu'il lit,
     * même quand des messages plus anciens s'ajoutent au-dessus.
     */
    private void replacerDefilement() {
        defilementPrevu = false;
        double hauteur = messages.getHeight();
        double visible = defilement.getViewportBounds().getHeight();
        double cachee = Math.max(0, hauteur - visible);
        boolean enBas = hautConnu >= hauteurConnue - visibleConnu - 2;
        double haut = enBas && !garderPosition ? cachee
                : hautConnu + (garderPosition ? hauteur - hauteurConnue : 0);
        if (hauteur != hauteurConnue) garderPosition = false;
        hauteurConnue = hauteur;
        visibleConnu = visible;
        hautConnu = Math.max(0, Math.min(cachee, haut));
        defilement.setVvalue(cachee == 0 ? 1.0 : hautConnu / cachee);
    }

    private HBox lienPlusAncien() {
        String contact = courant.nomUtilisateur();
        Hyperlink lien = new Hyperlink("Voir les messages plus anciens");
        lien.setOnAction(e -> {
            lien.setDisable(true);
            garderPosition = true;
            chargerPlusAncien(contact);
        });
        HBox ligne = new HBox(lien);
        ligne.setAlignment(Pos.CENTER);
        return ligne;
    }

    private void chargerPlusAncien(String conversation) {
        conversations.getOrDefault(conversation, List.of()).stream().filter(m -> !m.estLocal()).findFirst()
                .ifPresent(m -> nav.service().chargerPlusAncien(conversation, m.id()));
    }

    /** L'historique complète la conversation sans effacer ce qui est arrivé depuis l'ouverture de la session. */
    @Override
    public void onHistorique(String contact, List<MessageChat> anciens, boolean encore) {
        Map<String, MessageChat> parId = new HashMap<>();
        conversations.getOrDefault(contact, List.of()).forEach(m -> parId.put(m.id(), m));
        anciens.stream().filter(m -> !masques.contains(m.id()))
                .forEach(m -> parId.merge(m.id(), m, (local, serveur) -> serveur.avecStatut(local.statut())));
        List<MessageChat> tout = new ArrayList<>(parId.values());
        tout.sort(Comparator.comparing(MessageChat::date).thenComparing(MessageChat::id));
        conversations.put(contact, tout);
        if (encore) resteAnciens.add(contact);
        else resteAnciens.remove(contact);
        if (estOuverte(contact)) {
            afficherConversation();
            marquerLus(contact);
            if (cible != null) chercherCible();
        }
        actualiserListe();
    }

    @Override
    public void allerA(String messageId) {
        cible = messageId;
        chercherCible();
    }

    /** Remonte l'historique page par page jusqu'au message cherché. */
    private void chercherCible() {
        BulleMessage b = bulles.get(cible);
        if (b != null) {
            cible = null;
            racine.applyCss();
            racine.layout();
            replacerDefilement();
            double visible = defilement.getViewportBounds().getHeight();
            double cachee = messages.getHeight() - visible;
            double haut = b.getBoundsInParent().getMinY() - visible / 3;
            if (cachee > 0) defilement.setVvalue(Math.max(0, Math.min(1, haut / cachee)));
            b.surligner(true);
            PauseTransition fin = new PauseTransition(Duration.seconds(2));
            fin.setOnFinished(e -> b.surligner(false));
            fin.play();
        } else if (resteAnciens.contains(courant.nomUtilisateur())) {
            chargerPlusAncien(courant.nomUtilisateur());
        } else {
            cible = null;
            onInformation("Ce message n'est plus disponible.");
        }
    }

    private void ajouterBulle(MessageChat m) {
        boolean deMoi = m.expediteur().equals(moi());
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
            ligne.setPadding(new Insets(0, 0, 8, 0));
            messages.getChildren().add(positionFin(), ligne);
        }
        boolean debutSerie = nouveauJour || !precedente.message().expediteur().equals(m.expediteur());
        String auteur = debutSerie && !deMoi && estGroupe(courant) ? nav.nomDe(m.expediteur()) : null;
        BulleMessage b = new BulleMessage(m, deMoi, debutSerie, auteur, this);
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

    // ---- Messages épinglés ----

    private void chargerEpingles() {
        String conversation = courant.nomUtilisateur();
        nav.service().messagesEpingles(conversation).thenAccept(liste -> Platform.runLater(() -> {
            if (estOuverte(conversation)) majEpingles(liste);
        }));
    }

    private void majEpingles(List<MessageChat> liste) {
        epingles = liste;
        epingleSuivante = 0;
        afficher(bandeauEpingle, !liste.isEmpty());
        if (!liste.isEmpty()) {
            Emojis.ecrire(bandeauEpingle, "📌  " + liste.get(0).resume().replaceAll("\\s+", " ")
                    + (liste.size() > 1 ? "   (" + liste.size() + " messages épinglés)" : ""), 620, 90);
        }
    }

    /** Chaque clic montre l'épinglé suivant. */
    @FXML
    private void montrerEpingle() {
        if (epingles.isEmpty()) return;
        allerA(epingles.get(epingleSuivante).id());
        epingleSuivante = (epingleSuivante + 1) % epingles.size();
    }

    // ---- Messages reçus et modifiés ----

    @Override
    public void onMessageRecu(MessageChat m) {
        String conversation = m.conversation(moi());
        finEcriture(conversation);
        if (!ajouter(conversation, m)) return;
        if (estOuverte(conversation)) marquerLus(conversation);
        else nonLus.merge(conversation, 1, Integer::sum);
        actualiserListe();
    }

    @Override
    public void onMessageEnvoye(MessageChat m) {
        ajouter(m.conversation(moi()), m);
        actualiserListe();
    }

    /** Faux si ce message est déjà connu. */
    private boolean ajouter(String conversation, MessageChat m) {
        List<MessageChat> liste = conversations.computeIfAbsent(conversation, k -> new ArrayList<>());
        if (liste.stream().anyMatch(x -> x.id().equals(m.id()))) return false;
        liste.add(m);
        if (estOuverte(conversation)) ajouterBulle(m);
        return true;
    }

    private void marquerLus(String conversation) {
        boolean compte = nonLus.remove(conversation) != null;
        List<MessageChat> liste = conversations.getOrDefault(conversation, new ArrayList<>());
        boolean affiche = liste.stream().anyMatch(m -> !m.expediteur().equals(moi()) && !m.estSupprime()
                && m.statut() != MessageChat.Statut.LU);
        if (!compte && !affiche && !marqueeNonLue(conversation)) return;
        if (marqueeNonLue(conversation)) regler(conversation, estArchivee(conversation), false);
        nav.service().marquerConversationLue(conversation);
        liste.replaceAll(m -> m.expediteur().equals(moi()) ? m : m.avecStatut(MessageChat.Statut.LU));
        listeContacts.refresh();
    }

    @Override
    public void onNonLus(String contact, int nombre) {
        if (estOuverte(contact)) return;
        nonLus.put(contact, nombre);
        actualiserListe();
    }

    @Override
    public void onMessageConfirme(String idLocal, MessageChat m) {
        CompletableFuture<byte[]> fichier = fichiers.remove(idLocal);
        if (fichier != null) fichiers.put(m.id(), fichier);
        if (masques.contains(idLocal)) {
            masques.add(m.id());
            nav.service().supprimerPourMoi(m.id());
            return;
        }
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
                b.setMessage(m);
                bulles.put(m.id(), b);
            }
        }
        listeContacts.refresh();
    }

    @Override
    public void onStatutMessage(String messageId, MessageChat.Statut statut) {
        remplacer(messageId, m -> m.avecStatut(statut));
    }

    @Override
    public void onMessageModifie(MessageChat nouveau) {
        remplacer(nouveau.id(), m -> m.estSupprime() ? m : nouveau.avecStatut(m.statut()));
        if (estOuverte(nouveau.conversation(moi()))) chargerEpingles();
    }

    @Override
    public void onMessageSupprime(String messageId) {
        remplacer(messageId, MessageChat::supprime);
        if (epingles.stream().anyMatch(m -> m.id().equals(messageId)) && courant != null) chargerEpingles();
    }

    private void remplacer(String messageId, java.util.function.UnaryOperator<MessageChat> changement) {
        for (List<MessageChat> liste : conversations.values()) {
            liste.replaceAll(m -> m.id().equals(messageId) ? changement.apply(m) : m);
        }
        BulleMessage b = bulles.get(messageId);
        if (b != null) b.setMessage(changement.apply(b.message()));
        listeContacts.refresh();
    }

    // ---- Actions sur un message ----

    @Override
    public String nomDe(String nomUtilisateur) {
        return nomUtilisateur.equals(moi()) ? "Toi" : nav.nomDe(nomUtilisateur);
    }

    /** Un message pas encore enregistré par le serveur ne peut être que copié ou retiré de l'écran. */
    @Override
    public ContextMenu menu(MessageChat m) {
        ContextMenu menu = new ContextMenu();
        boolean deMoi = m.expediteur().equals(moi());
        if (!m.estLocal() && !m.estSupprime()) {
            boolean epingle = m.details().epingle(), etoile = m.details().etoile();
            menu.getItems().addAll(choixReaction(m, menu),
                    item("Répondre", () -> saisie.repondre(m, nomDe(m.expediteur()))),
                    item("Transférer", () -> transferer(m)),
                    item(epingle ? "Désépingler" : "Épingler", () -> nav.service().epingler(m.id(), !epingle)),
                    item(etoile ? "Retirer des importants" : "Marquer comme important",
                            () -> nav.service().etoiler(m.id(), !etoile)));
            if (m.details().piece() != null) menu.getItems().add(item("Enregistrer le fichier", () -> enregistrer(m)));
            if (!deMoi) menu.getItems().add(item("Marquer comme non lu", () -> marquerNonLue(m.conversation(moi()))));
        }
        if (!m.texte().isEmpty()) menu.getItems().add(item("Copier le texte", () -> {
            ClipboardContent contenu = new ClipboardContent();
            contenu.putString(m.texte());
            Clipboard.getSystemClipboard().setContent(contenu);
        }));
        if (!menu.getItems().isEmpty()) menu.getItems().add(new SeparatorMenuItem());
        menu.getItems().add(item("Supprimer pour moi", () -> supprimerPourMoi(m)));
        if (deMoi && !m.estLocal() && !m.estSupprime()) {
            menu.getItems().add(danger(item("Supprimer pour tout le monde",
                    () -> nav.service().supprimerPourTous(m.id()))));
        }
        return menu;
    }

    private CustomMenuItem choixReaction(MessageChat m, ContextMenu menu) {
        String mienne = m.details().reactions().stream().filter(r -> r.auteur().equals(moi()))
                .map(r -> r.emoji()).findFirst().orElse("");
        HBox ligne = new HBox(2);
        for (String emoji : REACTIONS) {
            var bouton = SaisieMessage.boutonEmoji(emoji, e -> {
                menu.hide();
                nav.service().reagir(m.id(), e.equals(mienne) ? "" : e);
            });
            if (emoji.equals(mienne)) bouton.getStyleClass().add("reaction-choisie");
            ligne.getChildren().add(bouton);
        }
        CustomMenuItem choix = new CustomMenuItem(ligne, false);
        choix.getStyleClass().add("menu-emojis");
        return choix;
    }

    private void transferer(MessageChat m) {
        List<Contact> cibles = new ArrayList<>(tousContacts);
        cibles.sort(Comparator.comparing((Contact c) -> dateDernier(c.nomUtilisateur())).reversed());
        dialogues.choisirPlusieurs("Transférer à", cibles, "Transférer")
                .ifPresent(ids -> nav.service().transferer(m.id(), ids));
    }

    private void supprimerPourMoi(MessageChat m) {
        masques.add(m.id());
        nav.service().supprimerPourMoi(m.id());
        String conversation = m.conversation(moi());
        conversations.getOrDefault(conversation, new ArrayList<>()).removeIf(x -> x.id().equals(m.id()));
        if (estOuverte(conversation)) {
            afficherConversation();
            chargerEpingles();
        }
        actualiserListe();
    }

    @Override
    public CompletableFuture<byte[]> contenu(MessageChat m) {
        CompletableFuture<byte[]> connu = fichiers.get(m.id());
        if (connu != null && !connu.isCompletedExceptionally()) return connu;
        CompletableFuture<byte[]> demande = nav.service().telecharger(m.id());
        fichiers.put(m.id(), demande);
        return demande;
    }

    @Override
    public void enregistrer(MessageChat m) {
        FileChooser choix = new FileChooser();
        choix.setTitle("Enregistrer le fichier");
        // Le nom vient de l'expéditeur : seuls des caractères sans danger sont gardés.
        choix.setInitialFileName(m.details().piece().nom().replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_"));
        File f = choix.showSaveDialog(nav.stage());
        if (f == null) return;
        contenu(m).thenAcceptAsync(octets -> {
            String resultat;
            try {
                Files.write(f.toPath(), octets);
                resultat = "Enregistré : " + f.getName();
            } catch (IOException e) {
                resultat = "Enregistrement impossible : " + f.getName();
            }
            String texte = resultat;
            Platform.runLater(() -> onInformation(texte));
        });
    }

    @Override
    public void voirImage(MessageChat m, Image image) {
        dialogues.voirImage(image, m.details().piece().nom(), () -> enregistrer(m));
    }

    @Override
    public void lire(MessageChat m, Button bouton) {
        if (bouton == lectureEnCours) {
            MessageVocal.stopper();
            return;
        }
        contenu(m).thenAccept(wav -> Platform.runLater(() -> {
            try {
                MessageVocal.jouer(wav, () -> Platform.runLater(() -> {
                    bouton.setText("▶");
                    if (lectureEnCours == bouton) lectureEnCours = null;
                }));
                bouton.setText("⏸");
                lectureEnCours = bouton;
            } catch (Exception e) {
                onInformation("Message vocal illisible sur cet ordinateur.");
            }
        }));
    }

    @Override
    public void ouvrirDiscussion(String nomUtilisateur, String nomComplet) {
        if (nomUtilisateur.equals(moi())) onInformation("C'est ton propre compte.");
        else ouvrir(trouver(nomUtilisateur).orElse(new Contact(nomUtilisateur, nomComplet, false)));
    }

    // ---- Saisie ----

    @Override
    public void envoyer(String texte, DonneesFichier fichier, MessageChat reponseA) {
        envoyer(texte, fichier, reponseA, null);
    }

    @Override
    public void partagerContact(MessageChat reponseA) {
        dialogues.choisirContact("Envoyer un contact", personnes())
                .ifPresent(c -> envoyer("", null, reponseA, c));
    }

    private void envoyer(String texte, DonneesFichier fichier, MessageChat reponseA, Contact contact) {
        if (courant == null) return;
        String conversation = courant.nomUtilisateur();
        MessageChat m = nav.service().envoyer(conversation, texte, fichier, reponseA, contact);
        if (fichier != null) fichiers.put(m.id(), CompletableFuture.completedFuture(fichier.contenu()));
        allerEnBas();
        ajouter(conversation, m);
        actualiserListe();
    }

    @Override
    public void frappe(String texte) {
        long maintenant = System.currentTimeMillis();
        if (courant == null || texte.isBlank() || maintenant - derniereEcriture < INTERVALLE_ECRITURE_MS) return;
        derniereEcriture = maintenant;
        nav.service().signalerEcriture(courant.nomUtilisateur());
    }

    @Override
    public void informer(String texte) {
        onInformation(texte);
    }

    @Override
    public boolean enAppel() {
        return nav.enAppel();
    }

    /** Ouvre une discussion depuis une notification ou les captures d'écran. */
    public void ouvrir(String conversation) {
        trouver(conversation).ifPresent(this::ouvrir);
    }

    /** Utilisé par les captures d'écran. */
    public void ecrire(String texte) {
        saisie.ecrire(texte);
    }

    // ---- Appels et déconnexion ----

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
        saisie.reinitialiser();
        MessageVocal.stopper();
        InfoAppel a = nav.service().lancerAppel(courant.nomUtilisateur(), video);
        nav.ouvrirAppel(a, true);
    }

    @FXML
    private void simulerAppel() {
        if (nav.service() instanceof MockFacade mock) mock.simulerAppelEntrant();
    }

    @FXML
    private void deconnecter() {
        saisie.reinitialiser();
        MessageVocal.stopper();
        nav.service().deconnecter();
        nav.allerConnexion();
    }

    // ---- « En train d'écrire » ----

    @Override
    public void onEcriture(String contact) {
        ecrivent.add(contact);
        finsEcriture.computeIfAbsent(contact, k -> {
            PauseTransition p = new PauseTransition(Duration.seconds(5));
            p.setOnFinished(e -> finEcriture(k));
            return p;
        }).playFromStart();
        listeContacts.refresh();
        if (estOuverte(contact)) {
            majPresence();
            montrerBulleEcriture();
        }
    }

    private void finEcriture(String contact) {
        if (!ecrivent.remove(contact)) return;
        PauseTransition p = finsEcriture.get(contact);
        if (p != null) p.stop();
        listeContacts.refresh();
        if (estOuverte(contact)) {
            majPresence();
            cacherBulleEcriture();
        }
    }

    private void majPresence() {
        if (courant == null) return;
        boolean ecrit = ecrivent.contains(courant.nomUtilisateur());
        Discussion d = discussions.get(courant.nomUtilisateur());
        String presence = courant.enLigne() ? "en ligne" : "hors ligne";
        if (d != null && d.groupe() != null) {
            presence = String.join(", ", d.groupe().membres().stream()
                    .map(m -> m.nomUtilisateur().equals(moi()) ? "Toi" : m.nomComplet().split(" ")[0]).toList());
        }
        presenceContact.setText(ecrit ? "en train d'écrire…" : presence);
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
            bulleEcriture.setPadding(new Insets(6, 0, 0, 0));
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
}
