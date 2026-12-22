package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

public final class ValidationReseau {

    interface Action {
        void executer() throws Exception;
    }

    private static int ok;
    private static int erreurs;
    private static boolean trace;

    private ValidationReseau() {
    }

    public static void main(String[] args) {
        long debut = System.nanoTime();
        if (args.length >= 1 && "--externe".equals(args[0])) {
            if (args.length < 3) {
                System.out.println("Usage: ValidationReseau --externe <hote> <port> [--trace]");
                System.exit(2);
                return;
            }
            int port;
            try {
                port = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                System.out.println("[ERROR] ARGS     Port invalide : " + args[2]);
                System.exit(2);
                return;
            }
            trace = args.length >= 4 && "--trace".equals(args[3]);
            System.out.println("=== Validation reseau et securite - serveur autonome " + args[1] + ":" + port + " ===");
            ScenariosExterne.executerExterne(args[1], port);
            terminer(debut);
            return;
        }
        Set<String> choix = new LinkedHashSet<>();
        for (String arg : args) {
            if ("--trace".equals(arg)) {
                trace = true;
            } else if (arg != null && !arg.isBlank()) {
                choix.add(arg.trim().toLowerCase(Locale.ROOT));
            }
        }
        boolean tous = choix.isEmpty() || choix.contains("all");
        Set<String> connus = new LinkedHashSet<>(List.of("protocole", "connexion", "auth", "telephone", "presence",
                "session", "messages", "signaux", "audio", "video", "latence", "limites", "reconnexion"));
        for (String c : choix) {
            if (!"all".equals(c) && !connus.contains(c)) {
                System.out.println("[ERROR] ARGS     Scenario inconnu : " + c + " (attendus: all, "
                        + String.join(", ", connus) + ")");
                System.exit(2);
                return;
            }
        }
        System.out.println("=== Validation reseau et securite - serveur embarque ===");
        if (tous || choix.contains("protocole")) {
            ScenariosProtocole.executerProtocole();
        }
        if (tous || choix.contains("connexion")) {
            ScenariosConnexionAuth.executerConnexion();
        }
        if (tous || choix.contains("auth")) {
            ScenariosConnexionAuth.executerAuth();
        }
        if (tous || choix.contains("telephone")) {
            ScenariosTelephone.executerTelephone();
        }
        if (tous || choix.contains("presence")) {
            ScenariosPresenceSession.executerPresence();
        }
        if (tous || choix.contains("session")) {
            ScenariosPresenceSession.executerSession();
        }
        if (tous || choix.contains("messages")) {
            ScenariosMessages.executerMessages();
        }
        if (tous || choix.contains("signaux")) {
            ScenariosSignaux.executerSignaux();
        }
        if (tous || choix.contains("audio")) {
            ScenariosAudio.executerAudio();
        }
        if (tous || choix.contains("video")) {
            ScenariosVideo.executerVideo();
        }
        if (tous || choix.contains("latence")) {
            ScenariosLatenceLimites.executerLatence();
        }
        if (tous || choix.contains("limites")) {
            ScenariosLatenceLimites.executerLimites();
        }
        if (tous || choix.contains("reconnexion")) {
            ScenariosReconnexion.executerReconnexion();
        }
        terminer(debut);
    }

    private static void terminer(long debut) {
        long duree = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - debut);
        System.out.println();
        System.out.println("Resultat: " + ok + " OK, " + erreurs + " ERROR, duree " + duree + " ms");
        System.out.flush();
        System.exit(erreurs == 0 ? 0 : 1);
    }

    static void titre(String titre) {
        System.out.println();
        System.out.println("--- " + titre + " ---");
        System.out.flush();
    }

    static void executer(String code, String description, Action action) {
        long debut = System.nanoTime();
        try {
            action.executer();
            ok++;
            System.out.println(String.format("[OK]    %-8s %s (%d ms)", code, description,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - debut)));
        } catch (Throwable t) {
            erreurs++;
            String message = t.getMessage();
            if (message == null || message.isBlank()) {
                message = t.getClass().getSimpleName();
            }
            System.out.println(String.format("[ERROR] %-8s %s : %s", code, description, message));
            if (trace) {
                t.printStackTrace(System.out);
            }
            if (t instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
        System.out.flush();
    }

    static void verifier(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static void egal(Object attendu, Object obtenu, String message) {
        if (!Objects.equals(attendu, obtenu)) {
            throw new AssertionError(message + " : attendu=" + attendu + ", obtenu=" + obtenu);
        }
    }

    static void attendreErreur(CodeErreur codeAttendu, Action action) throws Exception {
        try {
            action.executer();
        } catch (ServiceClientException e) {
            if (e.getCode() != codeAttendu) {
                throw new AssertionError("Code attendu " + codeAttendu + " mais recu " + e.getCode()
                        + " (" + e.getMessage() + ")");
            }
            return;
        }
        throw new AssertionError("Une erreur " + codeAttendu + " etait attendue");
    }

    static void attendreIllegalArgument(Action action) throws Exception {
        try {
            action.executer();
        } catch (IllegalArgumentException e) {
            return;
        }
        throw new AssertionError("Une IllegalArgumentException etait attendue");
    }

    static void attendreIllegalState(Action action) throws Exception {
        try {
            action.executer();
        } catch (IllegalStateException e) {
            return;
        }
        throw new AssertionError("Une IllegalStateException etait attendue");
    }

    static <T> T recevoir(BlockingQueue<T> file, long delaiMs, String description) throws InterruptedException {
        T valeur = file.poll(delaiMs, TimeUnit.MILLISECONDS);
        if (valeur == null) {
            throw new AssertionError("Evenement non recu : " + description);
        }
        return valeur;
    }

    static void aucunEvenement(BlockingQueue<?> file, long delaiMs, String description) throws InterruptedException {
        Object valeur = file.poll(delaiMs, TimeUnit.MILLISECONDS);
        if (valeur != null) {
            throw new AssertionError("Evenement inattendu (" + description + ") : " + valeur);
        }
    }

    static void nettoyer(Serveur serveur, ClientServiceImpl... clients) {
        for (ClientServiceImpl client : clients) {
            if (client != null) {
                try {
                    client.close();
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (serveur != null) {
            try {
                serveur.arreter();
            } catch (RuntimeException ignored) {
            }
        }
    }

    static ClientServiceImpl connecterInscrireAuthentifier(Serveur serveur, ServeurTestSupport.EcouteurTest ecouteur,
                                                          String nomComplet, String nom, String motDePasse)
            throws Exception {
        return connecterInscrireAuthentifier(serveur, ecouteur, ServeurTestSupport.configurationSansReconnexion(),
                nomComplet, nom, motDePasse);
    }

    static ClientServiceImpl connecterInscrireAuthentifier(Serveur serveur, ServeurTestSupport.EcouteurTest ecouteur,
                                                          ConfigurationClient configuration, String nomComplet,
                                                          String nom, String motDePasse) throws Exception {
        ClientServiceImpl client = new ClientServiceImpl(ecouteur, configuration);
        boolean succes = false;
        try {
            client.connecter("localhost", serveur.getPort());
            client.inscrire(nomComplet, nom, motDePasse);
            client.authentifier(nom, motDePasse);
            egal(nom, ecouteur.connexions.poll(2, TimeUnit.SECONDS), "onConnexion pour " + nom);
            succes = true;
            return client;
        } finally {
            if (!succes) {
                client.close();
            }
        }
    }

    static String nomUnique(String prefixe) {
        return prefixe + Long.toString(System.nanoTime(), 36);
    }

    static byte[] serialiser(Object objet) throws Exception {
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        try (ObjectOutputStream sortie = new ObjectOutputStream(octets)) {
            sortie.writeObject(objet);
        }
        return octets.toByteArray();
    }

    static Object deserialiser(byte[] octets) throws Exception {
        try (ObjectInputStream entree = new ObjectInputStream(new ByteArrayInputStream(octets))) {
            entree.setObjectInputFilter(ma.ensi.messagerie.commun.protocole.FiltreDeserialisation.creer());
            return entree.readObject();
        }
    }
}
