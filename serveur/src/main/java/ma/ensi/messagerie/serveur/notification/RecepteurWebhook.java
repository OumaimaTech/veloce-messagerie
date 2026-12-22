package ma.ensi.messagerie.serveur.notification;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Petit programme de démonstration : il joue le rôle du service extérieur et affiche chaque notification reçue.
 * Il n'écoute que ce PC. Arguments facultatifs : port, secret.
 */
public final class RecepteurWebhook {

    private RecepteurWebhook() {
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8090;
        String secret = args.length > 1 ? args[1] : "";
        HttpServer serveur = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        serveur.createContext("/veloce", echange -> {
            String corps = new String(echange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean accepte = "POST".equals(echange.getRequestMethod()) && (secret.isEmpty()
                    || signatureValide(corps, secret, echange.getRequestHeaders()
                            .getFirst(NotificateurWebhook.ENTETE_SIGNATURE)));
            System.out.println(accepte ? "Notification reçue : " + corps : "Requête refusée : signature invalide");
            echange.sendResponseHeaders(accepte ? 204 : 401, -1);
            echange.close();
        });
        serveur.start();
        System.out.println("En attente des notifications sur http://localhost:" + port + "/veloce");
    }

    private static boolean signatureValide(String corps, String secret, String recue) {
        String attendue = "sha256=" + NotificateurWebhook.signer(corps, secret);
        return recue != null && MessageDigest.isEqual(attendue.getBytes(StandardCharsets.UTF_8),
                recue.getBytes(StandardCharsets.UTF_8));
    }
}
