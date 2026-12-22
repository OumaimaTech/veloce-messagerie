package ma.ensi.messagerie.client.ui;

import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.FacadeClient;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.Discussion;
import ma.ensi.messagerie.client.facade.MessageChat;
import ma.ensi.messagerie.commun.protocole.Commande;
import ma.ensi.messagerie.commun.protocole.DetailsMessage;
import ma.ensi.messagerie.commun.protocole.DonneesFichier;
import ma.ensi.messagerie.commun.protocole.DonneesGroupe;
import ma.ensi.messagerie.commun.protocole.DonneesPiece;
import ma.ensi.messagerie.commun.protocole.UtilisateurConnecte;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * Faux serveur : simule des contacts, des réponses et des appels vidéo
 * pour développer l'interface sans lancer le serveur (option --demo).
 * Comme le vrai réseau, il appelle le listener depuis ses propres threads.
 */
public class MockFacade implements FacadeClient {

    private static final String[] REPONSES = {
            "D'accord, je regarde ça ce soir.",
            "Bonne idée. On en parle à la réunion ?",
            "Je viens de pousser ma branche.",
            "Tu peux m'envoyer la capture de l'écran ?",
            "Parfait, merci !",
            "Je teste de mon côté et je te dis."
    };

    private final ScheduledExecutorService executeur = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "mock-reseau");
        t.setDaemon(true);
        return t;
    });
    private final List<Contact> contacts = new CopyOnWriteArrayList<>();
    private final Map<String, MessageChat> messages = new ConcurrentHashMap<>();
    private final Map<String, byte[]> fichiers = new ConcurrentHashMap<>();
    private final AtomicInteger compteur = new AtomicInteger();
    private final Random hasard = new Random();

    private volatile EcouteurFacade listener = new EcouteurFacade() {};
    private record Compte(String nomUtilisateur, String nomComplet, String motDePasse) {}

    private final Map<String, Compte> comptes = new ConcurrentHashMap<>();
    private volatile String moi;
    private volatile boolean cameraActive = true;
    private volatile InfoAppel appelCourant;
    private ScheduledFuture<?> fluxVideo;
    private ScheduledFuture<?> presence;

    @Override
    public void setListener(EcouteurFacade listener) {
        this.listener = listener;
    }

    @Override
    public void seConnecter(String hote, int port, String telephone, String motDePasse) {
        executeur.schedule(() -> {
            Compte c = comptes.get(telephone);
            if (c == null || !c.motDePasse().equals(motDePasse)) {
                listener.onConnexionEchouee("Numéro ou mot de passe incorrect.");
            } else {
                ouvrirSession(c);
            }
        }, 600, TimeUnit.MILLISECONDS);
    }

    @Override
    public void inscrire(String hote, int port, String prenom, String nom, String telephone, String motDePasse) {
        executeur.schedule(() -> {
            Compte c = new Compte("moi", prenom + " " + nom, motDePasse);
            if (comptes.putIfAbsent(telephone, c) != null) {
                listener.onConnexionEchouee("Ce numéro est déjà associé à un compte.");
                return;
            }
            ouvrirSession(c);
        }, 600, TimeUnit.MILLISECONDS);
    }

    private void ouvrirSession(Compte compte) {
        moi = compte.nomUtilisateur();
        contacts.clear();
        contacts.addAll(List.of(
                new Contact("yasmine.a", "Yasmine Alaoui", true),
                new Contact("karim.b", "Karim Bennani", true),
                new Contact("salma.i", "Salma Idrissi", true),
                new Contact("omar.t", "Omar Tazi", false),
                new Contact("nadia.f", "Nadia Fassi", false)));
        listener.onConnexionReussie(new Contact(moi, compte.nomComplet(), true));
        listener.onListeUtilisateurs(List.copyOf(contacts));
        executeur.schedule(() -> listener.onEcriture("yasmine.a"), 600, TimeUnit.MILLISECONDS);
        executeur.schedule(() -> recevoir("yasmine.a",
                "Salut ! Tu as vu la nouvelle répartition du projet ?"), 2, TimeUnit.SECONDS);
        presence = executeur.scheduleAtFixedRate(this::changerPresence, 15, 15, TimeUnit.SECONDS);
    }

    @Override
    public void deconnecter() {
        if (presence != null) presence.cancel(false);
        arreterFlux();
        moi = null;
    }

    @Override
    public MessageChat envoyer(String destinataire, String texte, DonneesFichier fichier, MessageChat reponseA,
                               Contact contact) {
        int numero = compteur.incrementAndGet();
        DetailsMessage details = new DetailsMessage(
                fichier == null ? null : new DonneesPiece(fichier.nom(), fichier.type(), fichier.contenu().length),
                reponseA == null ? 0 : 1, reponseA == null ? "" : reponseA.expediteur(),
                reponseA == null ? "" : reponseA.resume(), contact == null ? "" : contact.nomUtilisateur(),
                false, false, false, List.of());
        String contenu = contact == null ? texte : contact.nomComplet();
        MessageChat local = new MessageChat("local-" + numero, moi, destinataire,
                contenu, Instant.now(), MessageChat.Statut.ENVOYE, details);
        MessageChat m = new MessageChat("m" + numero, moi, destinataire,
                contenu, local.date(), MessageChat.Statut.ENVOYE, details);
        messages.put(m.id(), m);
        if (fichier != null) fichiers.put(m.id(), fichier.contenu());
        executeur.schedule(() -> listener.onMessageConfirme(local.id(), m), 100, TimeUnit.MILLISECONDS);
        if (chercher(destinataire).map(Contact::enLigne).orElse(false)) {
            executeur.schedule(() -> listener.onStatutMessage(m.id(), MessageChat.Statut.LIVRE), 500, TimeUnit.MILLISECONDS);
            executeur.schedule(() -> listener.onStatutMessage(m.id(), MessageChat.Statut.LU), 1500, TimeUnit.MILLISECONDS);
            executeur.schedule(() -> listener.onEcriture(destinataire), 1000, TimeUnit.MILLISECONDS);
            executeur.schedule(() -> recevoir(destinataire, REPONSES[hasard.nextInt(REPONSES.length)]),
                    2200, TimeUnit.MILLISECONDS);
        }
        return local;
    }

    @Override
    public void transferer(String messageId, List<String> conversations) {
        MessageChat m = messages.get(messageId);
        if (m == null) return;
        for (String c : conversations) {
            MessageChat copie = new MessageChat("m" + compteur.incrementAndGet(), moi, c, m.texte(), Instant.now(),
                    MessageChat.Statut.ENVOYE, m.details());
            messages.put(copie.id(), copie);
            executeur.execute(() -> listener.onMessageEnvoye(copie));
        }
    }

    @Override
    public void reagir(String messageId, String emoji) {
        modifier(messageId, d -> new DetailsMessage(d.piece(), d.reponseA(), d.auteurReponse(), d.extraitReponse(),
                d.contact(), d.transfere(), d.epingle(), d.etoile(),
                emoji.isEmpty() ? List.of() : List.of(new DetailsMessage.Reaction(moi, emoji))));
    }

    @Override
    public void epingler(String messageId, boolean actif) {
        modifier(messageId, d -> new DetailsMessage(d.piece(), d.reponseA(), d.auteurReponse(), d.extraitReponse(),
                d.contact(), d.transfere(), actif, d.etoile(), d.reactions()));
    }

    @Override
    public void etoiler(String messageId, boolean actif) {
        modifier(messageId, d -> new DetailsMessage(d.piece(), d.reponseA(), d.auteurReponse(), d.extraitReponse(),
                d.contact(), d.transfere(), d.epingle(), actif, d.reactions()));
    }

    private void modifier(String messageId, UnaryOperator<DetailsMessage> changement) {
        MessageChat m = messages.computeIfPresent(messageId, (id, x) -> x.avecDetails(changement.apply(x.details())));
        if (m != null) executeur.execute(() -> listener.onMessageModifie(m));
    }

    private CompletableFuture<List<MessageChat>> parmi(Predicate<MessageChat> filtre) {
        return CompletableFuture.completedFuture(messages.values().stream().filter(filtre)
                .sorted(Comparator.comparing(MessageChat::date).reversed()).toList());
    }

    @Override
    public CompletableFuture<List<MessageChat>> messagesEpingles(String conversation) {
        return parmi(m -> m.details().epingle() && m.conversation(moi).equals(conversation));
    }

    @Override
    public CompletableFuture<List<MessageChat>> messagesImportants() {
        return parmi(m -> m.details().etoile());
    }

    @Override
    public CompletableFuture<List<MessageChat>> rechercher(String texte) {
        return parmi(m -> m.texte().toLowerCase().contains(texte.toLowerCase()));
    }

    @Override
    public CompletableFuture<byte[]> telecharger(String messageId) {
        return CompletableFuture.completedFuture(fichiers.getOrDefault(messageId, new byte[0]));
    }

    @Override
    public void creerGroupe(String nom, List<String> membres) {
        Contact groupe = new Contact(Commande.PREFIXE_GROUPE + compteur.incrementAndGet(), nom, false);
        List<UtilisateurConnecte> tous = new ArrayList<>(List.of(new UtilisateurConnecte(moi, "Moi", true, 0)));
        membres.forEach(m -> chercher(m).ifPresent(c ->
                tous.add(new UtilisateurConnecte(c.nomUtilisateur(), c.nomComplet(), c.enLigne(), 0))));
        contacts.add(groupe);
        executeur.execute(() -> {
            listener.onListeUtilisateurs(List.copyOf(contacts));
            listener.onDiscussion(new Discussion(groupe, false, false, new DonneesGroupe(moi, tous)));
        });
    }

    @Override
    public void modifierGroupe(String groupe, Commande.ActionGroupe action, String valeur) {
        demoSeulement();
    }

    @Override
    public void archiver(String conversation, boolean archivee) {
    }

    @Override
    public void marquerNonLue(String conversation) {
    }

    @Override
    public void viderConversation(String conversation) {
        messages.values().removeIf(m -> m.conversation(moi).equals(conversation));
    }

    @Override
    public void ajouterContact(String cle) {
        demoSeulement();
    }

    @Override
    public void retirerContact(String nomUtilisateur) {
        demoSeulement();
    }

    @Override
    public void changerPhoto(byte[] image) {
        executeur.execute(() -> listener.onPhoto(moi, image));
    }

    private void demoSeulement() {
        executeur.execute(() -> listener.onInformation("Disponible avec le vrai serveur, pas en mode démo."));
    }

    @Override
    public void marquerLu(String messageId) {
    }

    @Override
    public void marquerConversationLue(String contact) {
    }

    @Override
    public void supprimerPourMoi(String messageId) {
    }

    @Override
    public void chargerPlusAncien(String contact, String avantMessageId) {
    }

    @Override
    public void supprimerPourTous(String messageId) {
        executeur.schedule(() -> listener.onMessageSupprime(messageId), 200, TimeUnit.MILLISECONDS);
    }

    @Override
    public void chargerHistorique(String contact) {
        String utilisateur = moi;
        if (!contact.equals("yasmine.a") || utilisateur == null) return;
        Instant hier = Instant.now().minus(1, ChronoUnit.DAYS);
        List<MessageChat> anciens = List.of(
                new MessageChat("h1", contact, utilisateur, "On se répartit les tâches demain ?",
                        hier, MessageChat.Statut.LU),
                new MessageChat("h2", utilisateur, contact, "Oui, je prends l'interface.",
                        hier.plusSeconds(60), MessageChat.Statut.LU));
        executeur.execute(() -> listener.onHistorique(contact, anciens, false));
    }

    @Override
    public void signalerEcriture(String destinataire) {
    }

    @Override
    public InfoAppel lancerAppel(String destinataire, boolean video) {
        InfoAppel a = new InfoAppel("a" + compteur.incrementAndGet(), moi, destinataire, video);
        appelCourant = a;
        executeur.schedule(() -> {
            if (appelCourant != a) return;
            if (chercher(destinataire).map(Contact::enLigne).orElse(false)) {
                listener.onAppelAccepte(a);
                demarrerFlux(a);
            } else {
                appelCourant = null;
                listener.onAppelRefuse(a);
            }
        }, 2500, TimeUnit.MILLISECONDS);
        return a;
    }

    /** Démo uniquement : un contact en ligne appelle en vidéo. */
    public void simulerAppelEntrant() {
        List<Contact> enLigne = contacts.stream().filter(Contact::enLigne).toList();
        if (enLigne.isEmpty() || moi == null) return;
        Contact c = enLigne.get(hasard.nextInt(enLigne.size()));
        InfoAppel a = new InfoAppel("a" + compteur.incrementAndGet(), c.nomUtilisateur(), moi, true);
        appelCourant = a;
        executeur.execute(() -> listener.onAppelEntrant(a));
    }

    @Override
    public void accepterAppel(String appelId) {
        InfoAppel a = appelCourant;
        if (a != null && a.id().equals(appelId)) demarrerFlux(a);
    }

    @Override
    public void refuserAppel(String appelId) {
        appelCourant = null;
    }

    @Override
    public void raccrocher(String appelId) {
        arreterFlux();
        appelCourant = null;
    }

    @Override
    public void couperMicro(boolean coupe) {
    }

    @Override
    public void couperCamera(boolean coupee) {
        cameraActive = !coupee;
    }

    @Override
    public boolean cameraCoupee() { return !cameraActive; }

    @Override
    public boolean videoDisponible() {
        return true;
    }

    private void recevoir(String expediteur, String texte) {
        if (moi == null) return;
        MessageChat m = new MessageChat("m" + compteur.incrementAndGet(), expediteur, moi,
                texte, Instant.now(), MessageChat.Statut.LIVRE);
        messages.put(m.id(), m);
        listener.onMessageRecu(m);
    }

    private void changerPresence() {
        int i = 3 + hasard.nextInt(2);
        if (i < contacts.size()) {
            Contact c = contacts.get(i);
            contacts.set(i, c.avecPresence(!c.enLigne()));
            listener.onListeUtilisateurs(List.copyOf(contacts));
        }
    }

    private Optional<Contact> chercher(String nom) {
        return contacts.stream().filter(c -> c.nomUtilisateur().equals(nom)).findFirst();
    }

    private synchronized void demarrerFlux(InfoAppel a) {
        arreterFlux();
        if (!a.video()) return;
        long debut = System.nanoTime();
        fluxVideo = executeur.scheduleAtFixedRate(() -> {
            double t = (System.nanoTime() - debut) / 1e9;
            listener.onImageVideoDistante(a.id(), imageDistante(t));
            if (cameraActive) listener.onImageVideoLocale(imageLocale(t));
        }, 0, 66, TimeUnit.MILLISECONDS);
    }

    private synchronized void arreterFlux() {
        if (fluxVideo != null) fluxVideo.cancel(false);
        fluxVideo = null;
    }

    private static BufferedImage imageDistante(double t) {
        BufferedImage img = new BufferedImage(320, 240, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(70, 90, 200), 0, 240, new Color(225, 215, 190)));
        g.fillRect(0, 0, 320, 240);
        float cx = (float) (150 + 40 * Math.sin(t * 0.9)), cy = (float) (115 + 12 * Math.sin(t * 1.7));
        g.setPaint(new RadialGradientPaint(cx - 28, cy - 30, 95,
                new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(255, 196, 150), new Color(205, 105, 60), new Color(30, 14, 8)}));
        g.fill(new Ellipse2D.Float(cx - 70, cy - 70, 140, 140));
        g.setStroke(new BasicStroke(5));
        g.setColor(new Color(30, 30, 30));
        double r0 = (t * 18) % 12;
        for (double r = r0; r < 52; r += 12) {
            g.draw(new Ellipse2D.Double(262 - r, 190 - r, 2 * r, 2 * r));
        }
        g.dispose();
        return img;
    }

    private static BufferedImage imageLocale(double t) {
        BufferedImage img = new BufferedImage(160, 120, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(40, 40, 44), 160, 120, new Color(110, 105, 95)));
        g.fillRect(0, 0, 160, 120);
        g.translate(80, 64);
        g.rotate(t * 0.6);
        g.setColor(new Color(236, 235, 230));
        g.fillRoundRect(-26, -26, 52, 52, 10, 10);
        g.dispose();
        return img;
    }
}
