package ma.ensi.messagerie.commun.protocole;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocoleTest {

    @Test
    void configurationAudioCorrespondAuxFrequences() {
        assertEquals(16_000f, ConfigurationAudio.FREQUENCE_ECHANTILLONNAGE);
        assertEquals(16, ConfigurationAudio.RESOLUTION_BITS);
        assertEquals(1, ConfigurationAudio.CANAUX);
        assertTrue(ConfigurationAudio.SIGNE);
        assertFalse(ConfigurationAudio.BIG_ENDIAN);
        assertEquals(20, ConfigurationAudio.TAILLE_BLOC_MS);
        assertEquals(320, ConfigurationAudio.ECHANTILLONS_PAR_BLOC);
        assertEquals(640, ConfigurationAudio.OCTETS_PAR_BLOC);
    }

    @Test
    void normaliseEtValideLesNomsUtilisateurs() {
        assertEquals("ahlam.01", ValidateurProtocole.normaliserNomUtilisateur("  Ahlam.01 "));
        ValidateurProtocole.validerNomUtilisateur("ahlam_01");
        ValidateurProtocole.validerNomUtilisateur("user-name.42");
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerNomUtilisateur("ab"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerNomUtilisateur("a b c"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerNomUtilisateur("utilisateur@mail"));
        assertThrows(IllegalArgumentException.class,
                () -> ValidateurProtocole.normaliserNomUtilisateur(null));
    }

    @Test
    void valideNomCompletMotDePasseEtContenu() {
        assertEquals("Ahlam El Idrissi", ValidateurProtocole.validerNomComplet("  Ahlam El Idrissi  "));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerNomComplet("   "));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerNomComplet("a".repeat(81)));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerNomComplet("nom\ninjecte"));

        ValidateurProtocole.validerMotDePasse("motdepasse1");
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerMotDePasse("court"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerMotDePasse("        "));
        assertThrows(IllegalArgumentException.class,
                () -> ValidateurProtocole.validerMotDePasse("a".repeat(129)));

        ValidateurProtocole.validerContenu("Bonjour");
        ValidateurProtocole.validerContenu("x".repeat(ConstantesProtocole.TAILLE_MAX_CONTENU));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerContenu("   "));
        assertThrows(IllegalArgumentException.class,
                () -> ValidateurProtocole.validerContenu("x".repeat(ConstantesProtocole.TAILLE_MAX_CONTENU + 1)));
    }

    @Test
    void validePortsAdressesEtSignaux() {
        ValidateurProtocole.validerPort(5000);
        ValidateurProtocole.validerPort(65_535);
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerPort(0));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerPort(70_000));
        ValidateurProtocole.validerAdresse("localhost");
        ValidateurProtocole.validerAdresse("192.168.1.20");
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerAdresse(" "));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerAdresse("local host"));

        DonneesSignalAppel signal = new DonneesSignalAppel("appel-1", TypeSignalAppel.INVITATION, "ahlam",
                "karim", true, System.currentTimeMillis());
        ValidateurProtocole.validerSignal(signal);
        DonneesSignalAppel versSoiMeme = new DonneesSignalAppel("appel-1", TypeSignalAppel.INVITATION, "ahlam",
                "Ahlam", true, System.currentTimeMillis());
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerSignal(versSoiMeme));
        DonneesSignalAppel idInvalide = new DonneesSignalAppel("appel 1!", TypeSignalAppel.FIN, "ahlam",
                "karim", false, System.currentTimeMillis());
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.validerSignal(idInvalide));
    }

    @Test
    void serialisationEtDeserialisationFiltreeDesTrames() throws Exception {
        UtilisateurConnecte ahlam = UtilisateurConnecte.enLigne("ahlam", "Ahlam El Idrissi", 1_000L);
        UtilisateurConnecte karim = UtilisateurConnecte.enLigne("karim", "Karim Bennani", 2_000L);
        DonneesMessage message = DonneesMessage.texte(7L, "ahlam", "karim", "Bonjour Karim", 3_000L);
        Reponse reponse = Reponse.messageRecu(message);
        Reponse liste = Reponse.listeConnectes(List.of(ahlam, karim));
        DonneesSignalAppel signal = new DonneesSignalAppel("appel-42", TypeSignalAppel.INVITATION, "ahlam", "karim",
                true, 4_000L);
        Requete requete = Requete.signalAppel(9L, signal);

        assertEquals(reponse, lire(ecrire(reponse)));
        assertEquals(liste, lire(ecrire(liste)));
        assertEquals(requete, lire(ecrire(requete)));
        Requete connexion = Requete.connexion(11L, "ahlam", "motdepasse1");
        assertEquals(connexion, lire(ecrire(connexion)));
        Reponse succes = Reponse.succesConnexion(12L, ahlam, List.of(ahlam, karim), "session-1");
        assertEquals(succes, lire(ecrire(succes)));
    }

    @Test
    void filtreRefuseLesClassesHorsProtocole() throws Exception {
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        try (ObjectOutputStream sortie = new ObjectOutputStream(octets)) {
            sortie.writeObject(new HashMap<>(Map.of("cle", "valeur")));
        }
        assertThrows(InvalidClassException.class, () -> lire(octets.toByteArray()));
    }

    private static byte[] ecrire(Object objet) throws Exception {
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        try (ObjectOutputStream sortie = new ObjectOutputStream(octets)) {
            sortie.writeObject(objet);
        }
        return octets.toByteArray();
    }

    private static Object lire(byte[] octets) throws Exception {
        try (ObjectInputStream entree = new ObjectInputStream(new ByteArrayInputStream(octets))) {
            entree.setObjectInputFilter(FiltreDeserialisation.creer());
            return entree.readObject();
        }
    }
}
