package ma.ensi.messagerie.serveur.reseau;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

public final class FournisseurSmsHttp implements ServiceSms {

    private final URI uri;
    private final String cleApi;
    private final String expediteur;
    private final HttpClient clientHttp;

    public FournisseurSmsHttp(URI uri, String cleApi, String expediteur) {
        this.uri = Objects.requireNonNull(uri, "uri");
        this.cleApi = cleApi == null ? "" : cleApi;
        this.expediteur = expediteur == null || expediteur.isBlank() ? "Messagerie" : expediteur.trim();
        this.clientHttp = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    @Override
    public void envoyerCode(String numeroTelephone, String code) throws SmsException {
        String message = "Votre code de verification est " + code + ". Il expire dans 5 minutes.";
        String corps = "{\"to\":\"" + echapper(numeroTelephone) + "\",\"from\":\"" + echapper(expediteur)
                + "\",\"message\":\"" + echapper(message) + "\"}";
        HttpRequest.Builder requete = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corps, StandardCharsets.UTF_8));
        if (!cleApi.isBlank()) {
            requete.header("Authorization", "Bearer " + cleApi);
        }
        try {
            HttpResponse<String> reponse = clientHttp.send(requete.build(), HttpResponse.BodyHandlers.ofString());
            if (reponse.statusCode() < 200 || reponse.statusCode() >= 300) {
                throw new SmsException("Le fournisseur SMS a repondu avec le statut " + reponse.statusCode());
            }
        } catch (IOException e) {
            throw new SmsException("Envoi SMS impossible", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SmsException("Envoi SMS interrompu", e);
        }
    }

    private static String echapper(String valeur) {
        StringBuilder resultat = new StringBuilder();
        for (int i = 0; i < valeur.length(); i++) {
            char caractere = valeur.charAt(i);
            switch (caractere) {
                case '"' -> resultat.append("\\\"");
                case '\\' -> resultat.append("\\\\");
                case '\n' -> resultat.append("\\n");
                case '\r' -> resultat.append("\\r");
                case '\t' -> resultat.append("\\t");
                default -> {
                    if (caractere < 0x20) {
                        resultat.append(String.format("\\u%04x", (int) caractere));
                    } else {
                        resultat.append(caractere);
                    }
                }
            }
        }
        return resultat.toString();
    }
}
