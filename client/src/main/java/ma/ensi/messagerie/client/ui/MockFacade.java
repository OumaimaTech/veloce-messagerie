package ma.ensi.messagerie.client.ui;

import ma.ensi.messagerie.client.facade.EcouteurFacade;
import ma.ensi.messagerie.client.facade.FacadeClient;
import ma.ensi.messagerie.client.facade.Contact;
import ma.ensi.messagerie.client.facade.InfoAppel;
import ma.ensi.messagerie.client.facade.MessageChat;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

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
    public MessageChat envoyerMessage(String destinataire, String texte) {
        int numero = compteur.incrementAndGet();
        MessageChat local = new MessageChat("local-" + numero, moi, destinataire,
                texte, Instant.now(), MessageChat.Statut.ENVOYE);
        MessageChat m = new MessageChat("m" + numero, moi, destinataire,
                texte, local.date(), MessageChat.Statut.ENVOYE);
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
    public void marquerLu(String messageId) {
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
        executeur.execute(() -> listener.onHistorique(contact, anciens));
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
        listener.onMessageRecu(new MessageChat("m" + compteur.incrementAndGet(), expediteur, moi,
                texte, Instant.now(), MessageChat.Statut.LIVRE));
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
