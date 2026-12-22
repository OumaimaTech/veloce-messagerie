package ma.ensi.messagerie.commun.protocole;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

public final class TlsSupport {

    public static final String RESSOURCE_KEYSTORE_SERVEUR = "/tls/serveur.p12";
    public static final String RESSOURCE_TRUSTSTORE_CLIENT = "/tls/client-truststore.p12";
    public static final String ENV_MOT_DE_PASSE_KEYSTORE = "MESSAGERIE_KEYSTORE_PASSWORD";
    public static final String ENV_MOT_DE_PASSE_TRUSTSTORE = "MESSAGERIE_TRUSTSTORE_PASSWORD";
    public static final String PROPRIETE_KEYSTORE = "messagerie.tls.keystore";
    public static final String PROPRIETE_MOT_DE_PASSE_KEYSTORE = "messagerie.tls.keystore.password";
    public static final String PROPRIETE_MOT_DE_PASSE_TRUSTSTORE = "messagerie.tls.truststore.password";
    public static final String MOT_DE_PASSE_DEV_PAR_DEFAUT = "changeit";
    public static final String PROTOCOLE_TLS = "TLS";
    private static final String ALGORITHME_PKCS12 = "PKCS12";
    private static final String[] PROTOCOLES_PREFERES = {"TLSv1.3", "TLSv1.2"};

    private TlsSupport() {
    }

    /**
     * Certificat fourni par {@code -Dmessagerie.tls.keystore=fichier.p12}, sinon celui du projet,
     * qui n'est valable que pour localhost.
     */
    public static SSLContext contexteServeurParDefaut() {
        String fichier = System.getProperty(PROPRIETE_KEYSTORE, System.getProperty("veloce.keystore", ""));
        if (!fichier.isBlank()) {
            return creerContexteServeur(Path.of(fichier), motDePasseKeyStore());
        }
        return creerContexteServeurDepuisRessource(RESSOURCE_KEYSTORE_SERVEUR, motDePasseKeyStore());
    }

    public static SSLContext contexteClientParDefaut() {
        String chemin = System.getProperty("veloce.truststore");
        if (chemin != null) return creerContexteClient(Path.of(chemin), motDePasseTrustStore());
        return creerContexteClientDepuisRessource(RESSOURCE_TRUSTSTORE_CLIENT, motDePasseTrustStore());
    }

    public static SSLContext creerContexteServeur(Path keystore, char[] motDePasse) {
        try (InputStream entree = Files.newInputStream(keystore)) {
            return creerContexteServeur(entree, motDePasse);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de lire le keystore " + keystore, e);
        }
    }

    public static SSLContext creerContexteClient(Path truststore, char[] motDePasse) {
        try (InputStream entree = Files.newInputStream(truststore)) {
            return creerContexteClient(entree, motDePasse);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de lire le truststore " + truststore, e);
        }
    }

    public static SSLContext creerContexteServeur(InputStream keystore, char[] motDePasse) {
        try {
            KeyStore magasin = chargerMagasin(keystore, motDePasse);
            KeyManagerFactory fabricant = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            fabricant.init(magasin, motDePasse);
            SSLContext contexte = SSLContext.getInstance(PROTOCOLE_TLS);
            contexte.init(fabricant.getKeyManagers(), null, null);
            return contexte;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Initialisation TLS serveur impossible", e);
        }
    }

    public static SSLContext creerContexteClient(InputStream truststore, char[] motDePasse) {
        try {
            KeyStore magasin = chargerMagasin(truststore, motDePasse);
            TrustManagerFactory fabricant = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            fabricant.init(magasin);
            SSLContext contexte = SSLContext.getInstance(PROTOCOLE_TLS);
            contexte.init(null, fabricant.getTrustManagers(), null);
            return contexte;
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("Initialisation TLS client impossible", e);
        }
    }

    public static String[] protocolesAutorises(String[] protocolesSupportes) {
        List<String> autorises = new ArrayList<>();
        for (String prefere : PROTOCOLES_PREFERES) {
            for (String supporte : protocolesSupportes) {
                if (prefere.equals(supporte)) {
                    autorises.add(prefere);
                    break;
                }
            }
        }
        if (autorises.isEmpty()) {
            throw new IllegalStateException("Aucun protocole TLS moderne n'est supporte par ce JDK");
        }
        return autorises.toArray(String[]::new);
    }

    public static char[] motDePasseKeyStore() {
        return resoudreMotDePasse(PROPRIETE_MOT_DE_PASSE_KEYSTORE, ENV_MOT_DE_PASSE_KEYSTORE);
    }

    public static char[] motDePasseTrustStore() {
        return resoudreMotDePasse(PROPRIETE_MOT_DE_PASSE_TRUSTSTORE, ENV_MOT_DE_PASSE_TRUSTSTORE);
    }

    private static char[] resoudreMotDePasse(String propriete, String variableEnvironnement) {
        String valeur = System.getProperty(propriete);
        if (valeur == null || valeur.isEmpty()) {
            valeur = System.getenv(variableEnvironnement);
        }
        if (valeur == null || valeur.isEmpty()) {
            valeur = MOT_DE_PASSE_DEV_PAR_DEFAUT;
        }
        return valeur.toCharArray();
    }

    private static SSLContext creerContexteServeurDepuisRessource(String ressource, char[] motDePasse) {
        try (InputStream entree = TlsSupport.class.getResourceAsStream(ressource)) {
            if (entree == null) {
                throw new IllegalStateException("Ressource TLS introuvable : " + ressource);
            }
            return creerContexteServeur(entree, motDePasse);
        } catch (IOException e) {
            throw new IllegalStateException("Lecture de la ressource TLS impossible : " + ressource, e);
        }
    }

    private static SSLContext creerContexteClientDepuisRessource(String ressource, char[] motDePasse) {
        try (InputStream entree = TlsSupport.class.getResourceAsStream(ressource)) {
            if (entree == null) {
                throw new IllegalStateException("Ressource TLS introuvable : " + ressource);
            }
            return creerContexteClient(entree, motDePasse);
        } catch (IOException e) {
            throw new IllegalStateException("Lecture de la ressource TLS impossible : " + ressource, e);
        }
    }

    private static KeyStore chargerMagasin(InputStream entree, char[] motDePasse)
            throws GeneralSecurityException, IOException {
        KeyStore magasin = KeyStore.getInstance(ALGORITHME_PKCS12);
        magasin.load(entree, motDePasse);
        return magasin;
    }
}
