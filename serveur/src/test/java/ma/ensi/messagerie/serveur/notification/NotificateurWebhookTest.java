package ma.ensi.messagerie.serveur.notification;

import com.sun.net.httpserver.HttpServer;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.serveur.reseau.ConfigurationServeur;
import ma.ensi.messagerie.serveur.reseau.GestionnaireAuthentification;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NotificateurWebhookTest {

    private record Recu(String corps, String signature) {}

    private final BlockingQueue<Recu> recus = new LinkedBlockingQueue<>();
    private final AtomicInteger pannes = new AtomicInteger();
    private volatile int statutPanne = 503;
    private volatile long lenteurMs;
    private HttpServer http;
    private NotificateurWebhook webhook;

    @BeforeEach
    void demarrer() throws Exception {
        http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        http.createContext("/", e -> {
            String corps = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            recus.add(new Recu(corps, e.getRequestHeaders().getFirst(NotificateurWebhook.ENTETE_SIGNATURE)));
            try {
                Thread.sleep(lenteurMs);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
            e.sendResponseHeaders(pannes.getAndDecrement() > 0 ? statutPanne : 204, -1);
            e.close();
        });
        http.start();
        webhook = new NotificateurWebhook("http://127.0.0.1:" + http.getAddress().getPort() + "/", "cle", 20L);
    }

    @AfterEach
    void arreter() {
        webhook.close();
        http.stop(0);
    }

    private Recu recevoir() throws InterruptedException {
        Recu r = recus.poll(5, TimeUnit.SECONDS);
        assertNotNull(r, "aucune notification reçue");
        return r;
    }

    @Test
    void envoieUnJsonSigne() throws Exception {
        webhook.notifier(Notificateur.Evenement.NOUVEAU_MESSAGE, "Oumaima \"OA\"", "Karim", false);
        Recu r = recevoir();
        assertTrue(r.corps().contains("\"content\":\"Oumaima \\\"OA\\\" a écrit à Karim (hors ligne)\""), r.corps());
        assertTrue(r.corps().contains("\"enLigne\":false"));
        assertEquals("sha256=" + NotificateurWebhook.signer(r.corps(), "cle"), r.signature());
    }

    @Test
    void reessaieApresUnePanneMaisPasApresUnRefus() throws Exception {
        pannes.set(2);
        webhook.notifier(Notificateur.Evenement.APPEL_ENTRANT, "A", "B", true);
        String premier = recevoir().corps();
        assertEquals(premier, recevoir().corps());
        assertEquals(premier, recevoir().corps());
        assertNull(recus.poll(300, TimeUnit.MILLISECONDS));

        statutPanne = 404;
        pannes.set(1);
        webhook.notifier(Notificateur.Evenement.APPEL_ENTRANT, "A", "B", true);
        recevoir();
        assertNull(recus.poll(300, TimeUnit.MILLISECONDS));
    }

    @Test
    void refuseUneAdresseNonChiffreeHorsDuPc() {
        assertThrows(IllegalArgumentException.class, () -> new NotificateurWebhook("http://exemple.ma/x", ""));
        assertThrows(IllegalArgumentException.class, () -> new NotificateurWebhook("pas une adresse", ""));
        assertEquals("exemple.ma", new NotificateurWebhook("https://exemple.ma/jeton", "").hote());
    }

    @Test
    void leServeurNotifieSansAttendreNiDonnerLeTexte() throws Exception {
        lenteurMs = 1_500L;
        ConfigurationServeur config = new ConfigurationServeur(0, 20, 100, 60_000L, 1_000);
        GestionnaireAuthentification comptes = new GestionnaireAuthentification(config.iterationsPbkdf2());
        comptes.inscrire("Oumaima Alami", "oumaima", "motdepasse1");
        comptes.inscrire("Karim Bennani", "karim", "motdepasse1");
        try (Serveur serveur = new Serveur(TlsSupport.contexteServeurParDefaut(), config, comptes)) {
            serveur.definirNotificateur(webhook);
            long debut = System.nanoTime();
            serveur.envoyerMessagePrive("oumaima", "karim", "texte secret");
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - debut) < 1_000L);
            String corps = recevoir().corps();
            assertTrue(corps.contains("Oumaima Alami a écrit à Karim Bennani (hors ligne)"), corps);
            assertFalse(corps.contains("secret"));
        }
    }
}
