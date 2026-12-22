package ma.ensi.messagerie.commun.protocole;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelephoneProtocoleTest {

    @Test
    void normalisationDesNumerosDeTelephone() {
        assertEquals("+212612345678", ValidateurProtocole.normaliserTelephone("0612345678"));
        assertEquals("+212612345678", ValidateurProtocole.normaliserTelephone("06 12-34.56.78"));
        assertEquals("+212612345678", ValidateurProtocole.normaliserTelephone("00212612345678"));
        assertEquals("+212612345678", ValidateurProtocole.normaliserTelephone("+212 (0)612345678".replace("(0)", "")));
        assertEquals("+33612345678", ValidateurProtocole.normaliserTelephone("+33612345678"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserTelephone("12345"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserTelephone("06123456789"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserTelephone("abc"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserTelephone(null));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserTelephone("   "));
    }

    @Test
    void validationDesCodesSms() {
        assertEquals("012345", ValidateurProtocole.normaliserCodeSms(" 012345 "));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserCodeSms("12345"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserCodeSms("1234567"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserCodeSms("12ab56"));
        assertThrows(IllegalArgumentException.class, () -> ValidateurProtocole.normaliserCodeSms(null));
    }

    @Test
    void requetesTelephoneEtAudio() {
        Requete inscription = Requete.inscription(1L, "Ahlam", "ahlam", "motdepasse1", "0612345678");
        assertEquals(TypeRequete.INSCRIPTION, inscription.type());
        assertEquals("0612345678", inscription.telephone());
        Requete connexionTel = Requete.connexionTelephone(2L, "+212612345678", "motdepasse1");
        assertEquals(TypeRequete.CONNEXION_TELEPHONE, connexionTel.type());
        assertEquals("+212612345678", connexionTel.telephone());
        assertEquals("motdepasse1", connexionTel.motDePasse());
        Requete demande = Requete.demanderCodeSms(3L, "+212612345678");
        assertEquals(TypeRequete.DEMANDER_CODE_SMS, demande.type());
        Requete connexionSms = Requete.connexionSms(4L, "+212612345678", "012345");
        assertEquals(TypeRequete.CONNEXION_SMS, connexionSms.type());
        assertEquals("012345", connexionSms.codeSms());
        Requete verification = Requete.verifierTelephone(5L, "+212612345678", "012345");
        assertEquals(TypeRequete.VERIFIER_TELEPHONE, verification.type());
        Requete audio = Requete.preparerAudio(6L, "karim", "appel-1");
        assertEquals(TypeRequete.PREPARER_AUDIO, audio.type());
        assertEquals("karim", audio.destinataire());
        assertEquals("appel-1", audio.contenu());
        Requete video = Requete.preparerVideo(8L, "karim", "appel-2");
        assertEquals(TypeRequete.PREPARER_VIDEO, video.type());
        assertEquals("karim", video.destinataire());
        assertEquals("appel-2", video.contenu());
        Requete ancienne = Requete.inscription(7L, "Ahlam", "ahlam", "motdepasse1");
        assertEquals("", ancienne.telephone());
        assertEquals("", ancienne.codeSms());
    }

    @Test
    void utilisateurConnecteExposeTelephoneEtSerialisation() throws Exception {
        UtilisateurConnecte utilisateur = UtilisateurConnecte.enLigne("ahlam", "Ahlam El Idrissi", 100L,
                "+212612345678", true);
        assertTrue(utilisateur.enLigne());
        assertEquals("+212612345678", utilisateur.numeroTelephone());
        assertTrue(utilisateur.telephoneVerifie());
        UtilisateurConnecte ancien = UtilisateurConnecte.enLigne("karim", "Karim", 50L);
        assertEquals("", ancien.numeroTelephone());
        assertFalse(ancien.telephoneVerifie());
        Reponse reponse = Reponse.succesAudio(9L, "jeton-abc", 5001);
        assertTrue(reponse.succes());
        assertEquals("jeton-abc", reponse.jetonAudio());
        assertEquals(5001, reponse.portAudio());
        assertEquals("jeton-abc", reponse.jetonAudio());
        Reponse reponseVideo = Reponse.succesVideo(10L, "jeton-vid", 5002);
        assertTrue(reponseVideo.succes());
        assertEquals("jeton-vid", reponseVideo.jetonVideo());
        assertEquals(5002, reponseVideo.portVideo());
    }
}
