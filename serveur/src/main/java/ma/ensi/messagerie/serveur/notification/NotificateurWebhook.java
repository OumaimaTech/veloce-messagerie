package ma.ensi.messagerie.serveur.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Webhook : une requête HTTP POST en JSON vers une adresse choisie par l'administrateur, à chaque événement.
 * L'envoi se fait dans un thread à part : une adresse lente ou en panne ne ralentit pas la messagerie.
 */
public final class NotificateurWebhook implements Notificateur {

    public static final String ENTETE_SIGNATURE = "X-Veloce-Signature";

    private static final Logger LOG = LoggerFactory.getLogger(NotificateurWebhook.class);
    private static final Set<String> HOTES_LOCAUX = Set.of("localhost", "127.0.0.1", "[::1]");
    private static final int TENTATIVES = 3;
    private static final int FILE_MAX = 1_000;
    private static final Duration DELAI = Duration.ofSeconds(5);

    private final URI adresse;
    private final String secret;
    private final long pauseMs;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(DELAI).build();
    private final ThreadPoolExecutor envois = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(FILE_MAX), tache -> {
                Thread thread = new Thread(tache, "webhook");
                thread.setDaemon(true);
                return thread;
            });

    /** @param secret clé partagée avec le service qui reçoit, ou vide pour ne pas signer */
    public NotificateurWebhook(String adresse, String secret) {
        this(adresse, secret, 1_000L);
    }

    NotificateurWebhook(String adresse, String secret, long pauseMs) {
        this.adresse = verifier(adresse);
        this.secret = secret == null ? "" : secret;
        this.pauseMs = pauseMs;
    }

    private static URI verifier(String adresse) {
        URI uri = URI.create(adresse);
        boolean local = uri.getHost() != null && HOTES_LOCAUX.contains(uri.getHost());
        if (uri.getHost() == null || !("https".equals(uri.getScheme()) || local && "http".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("L'adresse du webhook doit commencer par https:// (http:// pour localhost)");
        }
        return uri;
    }

    /** Sans le chemin, qui contient souvent un jeton secret. */
    public String hote() {
        return adresse.getHost();
    }

    @Override
    public void notifier(Evenement evenement, String expediteur, String destinataire, boolean enLigne) {
        String corps = corps(evenement, expediteur, destinataire, enLigne);
        try {
            envois.execute(() -> envoyer(corps));
        } catch (RejectedExecutionException e) {
            LOG.warn("Notification webhook abandonnee : file pleine ou serveur en arret");
        }
    }

    /** Le champ « content » est la phrase à afficher ; c'est aussi le nom qu'attend un salon Discord. */
    private static String corps(Evenement evenement, String expediteur, String destinataire, boolean enLigne) {
        String phrase = switch (evenement) {
            case NOUVEAU_MESSAGE -> expediteur + " a écrit à " + destinataire;
            case APPEL_ENTRANT -> expediteur + " appelle " + destinataire;
        } + (enLigne ? "" : " (hors ligne)");
        return "{\"evenement\":\"" + evenement + "\",\"content\":\"" + echapper(phrase)
                + "\",\"expediteur\":\"" + echapper(expediteur) + "\",\"destinataire\":\"" + echapper(destinataire)
                + "\",\"enLigne\":" + enLigne + ",\"date\":\"" + Instant.now()
                + "\",\"allowed_mentions\":{\"parse\":[]}}";
    }

    private void envoyer(String corps) {
        HttpRequest.Builder requete = HttpRequest.newBuilder(adresse).timeout(DELAI)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(corps, StandardCharsets.UTF_8));
        if (!secret.isEmpty()) {
            requete.header(ENTETE_SIGNATURE, "sha256=" + signer(corps, secret));
        }
        String echec = "";
        for (int i = 1; i <= TENTATIVES; i++) {
            try {
                int statut = http.send(requete.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
                if (statut >= 200 && statut < 300) {
                    return;
                }
                echec = "statut " + statut;
                if (statut < 500 && statut != 429) {
                    break;
                }
            } catch (IOException e) {
                echec = e.getClass().getSimpleName();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (i < TENTATIVES && !attendre(i * pauseMs)) {
                return;
            }
        }
        LOG.warn("Webhook {} : notification non recue ({})", hote(), echec);
    }

    private static boolean attendre(long duree) {
        try {
            Thread.sleep(duree);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** HMAC-SHA256 : seul un serveur qui connaît le secret peut produire cette signature. */
    public static String signer(String corps, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(corps.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible", e);
        }
    }

    private static String echapper(String texte) {
        StringBuilder r = new StringBuilder();
        for (char c : texte.toCharArray()) {
            if (c == '"' || c == '\\') {
                r.append('\\').append(c);
            } else if (c < 0x20) {
                r.append(String.format("\\u%04x", (int) c));
            } else {
                r.append(c);
            }
        }
        return r.toString();
    }

    @Override
    public void close() {
        envois.shutdownNow();
    }
}
