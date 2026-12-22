import java.io.IOException;
import java.net.Inet4Address;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** Depuis la racine du projet, lancer java Veloce.java avec un JDK 21+. */
public class Veloce {
    static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    static final String JDK = System.getProperty("java.home");
    static final String JAVA = Path.of(JDK, "bin", WINDOWS ? "java.exe" : "java").toString();
    static final List<Process> enfants = new CopyOnWriteArrayList<>();
    static final int PORT = 5910;

    static Process lancer(List<String> commande, boolean lireSortie) throws IOException {
        var pb = new ProcessBuilder(commande).inheritIO();
        pb.environment().put("JAVA_HOME", JDK);
        if (lireSortie) pb.redirectOutput(ProcessBuilder.Redirect.PIPE).redirectErrorStream(true);
        Process p = pb.start();
        enfants.add(p);
        return p;
    }

    static void compiler() throws Exception {
        var cmd = new ArrayList<>(WINDOWS ? List.of("cmd.exe", "/d", "/c", "mvnw.cmd")
                                          : List.of("bash", "mvnw"));
        cmd.addAll(List.of("-B", "-ntp", "-q", "-DskipTests", "package"));
        System.out.println("Compilation de Veloce avec Maven...");
        if (lancer(cmd, false).waitFor() != 0) throw new IOException("Echec de la compilation Maven");
    }

    static void serveur(String ip, boolean reseau) throws Exception {
        var cmd = new ArrayList<>(List.of(JAVA, "--enable-native-access=ALL-UNNAMED",
                "-Dveloce.ecoute=" + ip, "-Dveloce.portVideo=" + (PORT + 2)));
        if (reseau) cmd.add("-Dveloce.keystore=tls-v1/serveur.p12");
        cmd.addAll(List.of("-jar", "serveur/target/serveur.jar", String.valueOf(PORT)));
        Process p = lancer(cmd, true);
        var pret = new CompletableFuture<Void>();
        Thread.startVirtualThread(() -> {
            try (var lignes = p.inputReader()) {
                String ligne;
                while ((ligne = lignes.readLine()) != null) {
                    System.out.println(ligne);
                    if (ligne.contains("Serveur pret : port=" + PORT + ",")) pret.complete(null);
                }
                pret.completeExceptionally(new IOException("Arret du serveur avant ouverture"));
            } catch (IOException e) {
                pret.completeExceptionally(e);
            }
        });
        pret.get(45, TimeUnit.SECONDS);
        System.out.println("Serveur Veloce sur " + ip + ":" + PORT);
    }

    static Process client(String ip, boolean reseau, boolean muet) throws IOException {
        var cmd = new ArrayList<>(List.of(JAVA, "--enable-native-access=ALL-UNNAMED",
                "-Dveloce.hote=" + ip, "-Dveloce.port=" + PORT, "-Dveloce.microCoupe=" + muet));
        if (reseau) cmd.add("-Dveloce.truststore=tls-v1/client.p12");
        cmd.addAll(List.of("-jar", "client/target/client.jar"));
        return lancer(cmd, false);
    }

    public static void main(String[] args) throws Exception {
        boolean reseau = args.length != 0;
        boolean hote = reseau && args[0].equals("hote");
        if (reseau && (args.length != 2 || !(hote || args[0].equals("client"))
                || !args[1].matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))) {
            throw new IllegalArgumentException("java Veloce.java [hote|client IPv4]");
        }
        String ip = reseau ? Inet4Address.getByName(args[1]).getHostAddress() : "127.0.0.1";
        if (reseau && (!Files.isRegularFile(Path.of("tls-v1/client.p12"))
                || (hote && !Files.isRegularFile(Path.of("tls-v1/serveur.p12"))))) {
            throw new IOException("Certificat absent dans tls-v1. Voir le README pour le test en reseau.");
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> enfants.forEach(Process::destroy)));
        compiler();
        if (!reseau || hote) serveur(ip, reseau);
        Process premier = client(ip, reseau, false);
        Process second = reseau ? null : client(ip, false, true);
        int code = premier.waitFor();
        if (second != null) code |= second.waitFor();
        if (code != 0) throw new IOException("Le client a quitte avec une erreur");
    }
}
