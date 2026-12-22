package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.CodecPaquetAudio;
import ma.ensi.messagerie.commun.protocole.PaquetAudio;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.service.ServiceClientException;
import ma.ensi.messagerie.commun.service.SessionAudio;
import ma.ensi.messagerie.serveur.reseau.GestionnaireCodesSms;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelephoneSmsAudioTest {

    private static final String TELEPHONE = "0612345678";
    private static final String TELEPHONE_NORMALISE = "+212612345678";

    @Test
    void inscriptionConnexionEtVerificationParSms() throws Exception {
        SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
        GestionnaireCodesSms codes = new GestionnaireCodesSms(300_000L, 0L, 5, 100, 900_000L);
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide(), sms, codes);
        ServeurTestSupport.EcouteurTest ecouteur1 = new ServeurTestSupport.EcouteurTest();
        ServeurTestSupport.EcouteurTest ecouteur2 = new ServeurTestSupport.EcouteurTest();
        ClientServiceImpl client1 = null;
        ClientServiceImpl client2 = null;
        try {
            client1 = new ClientServiceImpl(ecouteur1, ServeurTestSupport.configurationSansReconnexion());
            final ClientServiceImpl c1 = client1;
            client1.connecter("localhost", serveur.getPort());
            client1.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "06 12 34 56 78");
            client1.authentifierParTelephone("0612345678", "motdepasse1");
            assertTrue(client1.estAuthentifie());
            assertEquals("ahlam", client1.nomUtilisateurCourant());
            assertEquals(TELEPHONE_NORMALISE, client1.numeroTelephoneCourant());
            assertFalse(client1.telephoneVerifie());
            assertEquals("ahlam", ecouteur1.connexions.poll(2, TimeUnit.SECONDS));
            ecouteur1.attendreListe(liste -> liste.size() == 1
                    && TELEPHONE_NORMALISE.equals(liste.get(0).numeroTelephone())
                    && !liste.get(0).telephoneVerifie(), 3_000L);
            client1.demanderCodeSms("06 12 34 56 78");
            assertEquals(TELEPHONE_NORMALISE, ecouteur1.codesSmsEnvoyes.poll(2, TimeUnit.SECONDS));
            String code = sms.attendreCode(TELEPHONE_NORMALISE, 2_000L);
            assertTrue(code.matches("[0-9]{6}"));
            assertThrows(ServiceClientException.class, () -> c1.verifierTelephone(TELEPHONE, "000000".equals(code)
                    ? "111111" : "000000"));
            client1.verifierTelephone("0612345678", code);
            assertTrue(client1.telephoneVerifie());
            assertEquals(TELEPHONE_NORMALISE, ecouteur1.telephonesVerifies.poll(2, TimeUnit.SECONDS));
            ecouteur1.attendreListe(liste -> liste.size() == 1 && liste.get(0).telephoneVerifie(), 3_000L);
            assertThrows(ServiceClientException.class, () -> c1.verifierTelephone(TELEPHONE, code));
            sms.envois.clear();
            client2 = new ClientServiceImpl(ecouteur2, ServeurTestSupport.configurationSansReconnexion());
            final ClientServiceImpl c2 = client2;
            client2.connecter("localhost", serveur.getPort());
            client2.demanderCodeSms("0612345678");
            SupportAudioTest.EnvoiSms envoi = sms.envois.poll(2, TimeUnit.SECONDS);
            assertNotNull(envoi);
            String code2 = envoi.code();
            ServiceClientException erreur = assertThrows(ServiceClientException.class,
                    () -> c2.authentifierParSms(TELEPHONE, "000000".equals(code2) ? "111111" : "000000"));
            assertEquals(CodeErreur.CODE_SMS_INVALIDE, erreur.getCode());
            client2.authentifierParSms("0612345678", code2);
            assertTrue(client2.estAuthentifie());
            assertEquals("ahlam", client2.nomUtilisateurCourant());
            assertEquals(TELEPHONE_NORMALISE, client2.numeroTelephoneCourant());
            assertTrue(client2.telephoneVerifie());
            assertEquals("ahlam", ecouteur2.connexions.poll(2, TimeUnit.SECONDS));
        } finally {
            ValidationReseau.nettoyer(serveur, client1, client2);
        }
    }

    @Test
    void erreursTelephoneSmsEtLimitation() throws Exception {
        SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide(), sms);
        ClientServiceImpl client = null;
        try {
            client = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
            final ClientServiceImpl c = client;
            client.connecter("localhost", serveur.getPort());
            ServiceClientException telInvalide = assertThrows(ServiceClientException.class,
                    () -> c.inscrire("Ahlam", "ahlam", "motdepasse1", "12345"));
            assertEquals(CodeErreur.TELEPHONE_INVALIDE, telInvalide.getCode());
            ServiceClientException telInconnu = assertThrows(ServiceClientException.class,
                    () -> c.demanderCodeSms("0612345678"));
            assertEquals(CodeErreur.TELEPHONE_INTROUVABLE, telInconnu.getCode());
            ServiceClientException codeInvalide = assertThrows(ServiceClientException.class,
                    () -> c.authentifierParSms("0612345678", "12"));
            assertEquals(CodeErreur.CODE_SMS_INVALIDE, codeInvalide.getCode());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
            ServiceClientException doublon = assertThrows(ServiceClientException.class,
                    () -> c.inscrire("Autre", "autre", "motdepasse2", "+212612345678"));
            assertEquals(CodeErreur.TELEPHONE_EXISTANT, doublon.getCode());
            ServiceClientException mauvaisMdp = assertThrows(ServiceClientException.class,
                    () -> c.authentifierParTelephone("0612345678", "mauvaisMotDePasse"));
            assertEquals(CodeErreur.IDENTIFIANTS_INVALIDES, mauvaisMdp.getCode());
            ServiceClientException inconnu = assertThrows(ServiceClientException.class,
                    () -> c.authentifierParTelephone("0699999999", "motdepasse1"));
            assertEquals(CodeErreur.IDENTIFIANTS_INVALIDES, inconnu.getCode());
            client.demanderCodeSms("0612345678");
            String code = sms.attendreCode(TELEPHONE_NORMALISE, 2_000L);
            ServiceClientException trop = assertThrows(ServiceClientException.class,
                    () -> c.demanderCodeSms("0612345678"));
            assertEquals(CodeErreur.TROP_DE_CODES_SMS, trop.getCode());
            sms.echec.set(true);
            ServiceClientException masque = assertThrows(ServiceClientException.class,
                    () -> c.authentifierParSms("0612345678", "999999".equals(code) ? "888888" : "999999"));
            assertEquals(CodeErreur.CODE_SMS_INVALIDE, masque.getCode());
            sms.echec.set(false);
            client.authentifierParSms("0612345678", code);
            assertTrue(client.estAuthentifie());
            assertTrue(client.telephoneVerifie());
            ServiceClientException dejaAuth = assertThrows(ServiceClientException.class,
                    () -> c.demanderCodeSms("0699999999"));
            assertEquals(CodeErreur.DONNEES_INVALIDES, dejaAuth.getCode());
        } finally {
            ValidationReseau.nettoyer(serveur, client);
        }
    }

    @Test
    void codeSmsExpireEtTropDeTentatives() throws Exception {
        SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
        GestionnaireCodesSms codes = new GestionnaireCodesSms(120L, 0L, 3, 10, 60_000L);
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide(), sms, codes);
        ClientServiceImpl client = null;
        try {
            client = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
            client.connecter("localhost", serveur.getPort());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
            client.demanderCodeSms("0612345678");
            String code = sms.attendreCode(TELEPHONE_NORMALISE, 2_000L);
            Thread.sleep(160L);
            final ClientServiceImpl courant = client;
            ServiceClientException expire = assertThrows(ServiceClientException.class,
                    () -> courant.authentifierParSms("0612345678", code));
            assertEquals(CodeErreur.CODE_SMS_INVALIDE, expire.getCode());
            client.demanderCodeSms("0612345678");
            sms.envois.clear();
            client.demanderCodeSms("0612345678");
            SupportAudioTest.EnvoiSms envoi = sms.envois.poll(2, TimeUnit.SECONDS);
            assertNotNull(envoi);
            String code2 = envoi.code();
            String faux = "000000".equals(code2) ? "111111" : "000000";
            for (int i = 0; i < 3; i++) {
                ServiceClientException e = assertThrows(ServiceClientException.class,
                        () -> courant.authentifierParSms("0612345678", faux));
                assertEquals(CodeErreur.CODE_SMS_INVALIDE, e.getCode());
            }
            ServiceClientException bloque = assertThrows(ServiceClientException.class,
                    () -> courant.authentifierParSms("0612345678", code2));
            assertEquals(CodeErreur.CODE_SMS_INVALIDE, bloque.getCode());
        } finally {
            ValidationReseau.nettoyer(serveur, client);
        }
    }

    @Test
    void smsIndisponiblePropageErreur() throws Exception {
        SupportAudioTest.ServiceSmsCapture sms = new SupportAudioTest.ServiceSmsCapture();
        sms.echec.set(true);
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide(), sms);
        ClientServiceImpl client = null;
        try {
            client = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
            client.connecter("localhost", serveur.getPort());
            client.inscrire("Ahlam El Idrissi", "ahlam", "motdepasse1", "0612345678");
            final ClientServiceImpl courant = client;
            ServiceClientException erreur = assertThrows(ServiceClientException.class,
                    () -> courant.demanderCodeSms("0612345678"));
            assertEquals(CodeErreur.SMS_INDISPONIBLE, erreur.getCode());
        } finally {
            ValidationReseau.nettoyer(serveur, client);
        }
    }

    @Test
    void appelAudioBidirectionnelEtCoupureMicrophone() throws Exception {
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
        ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
        ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
        SupportAudioTest.CaptureAudioFactice sourceA = new SupportAudioTest.CaptureAudioFactice(0x11, 10L);
        SupportAudioTest.LectureAudioCapture sortieA = new SupportAudioTest.LectureAudioCapture();
        SupportAudioTest.CaptureAudioFactice sourceB = new SupportAudioTest.CaptureAudioFactice(0x22, 10L);
        SupportAudioTest.LectureAudioCapture sortieB = new SupportAudioTest.LectureAudioCapture();
        ClientServiceImpl clientA = null;
        ClientServiceImpl clientB = null;
        try {
            clientA = creerClient(ecouteurA, scellerAudio(sourceA, sortieA));
            clientB = creerClient(ecouteurB, scellerAudio(sourceB, sortieB));
            connecterInscrireAuthentifier(clientA, serveur, "Ahlam El Idrissi", "ahlam", "motdepasse1");
            connecterInscrireAuthentifier(clientB, serveur, "Karim Bennani", "karim", "motdepasse2");
            SessionAudio sessionA = clientA.demarrerAppelAudio("KARIM", "appel-audio-1");
            SessionAudio sessionB = clientB.demarrerAppelAudio("ahlam", "appel-audio-1");
            assertNotNull(sessionA);
            assertNotNull(sessionB);
            assertEquals("appel-audio-1", sessionA.getAppelId());
            assertEquals("karim", sessionA.getDestinataire());
            assertEquals("ahlam", sessionA.getUtilisateur());
            assertTrue(sessionA.estActif());
            assertEquals(sessionA, clientA.appelAudioActif());
            assertTrue(sortieB.attendreBloc((byte) 0x11, 3_000L));
            assertTrue(sortieA.attendreBloc((byte) 0x22, 3_000L));
            assertTrue(sessionA.getPaquetsEnvoyes() > 0L);
            assertTrue(sessionB.getPaquetsEnvoyes() > 0L);
            assertTrue(sessionA.getPaquetsRecus() > 0L);
            assertTrue(sessionB.getPaquetsRecus() > 0L);
            clientA.couperMicrophone(true);
            assertTrue(clientA.microphoneCoupe());
            assertTrue(sessionA.estMicrophoneCoupe());
            Thread.sleep(120L);
            sortieB.vider();
            long envoyesAvant = sessionA.getPaquetsEnvoyes();
            long blocsAvant = sourceA.blocsLus();
            assertTrue(sortieB.aucunBloc((byte) 0x11, 250L));
            assertEquals(envoyesAvant, sessionA.getPaquetsEnvoyes());
            assertTrue(sourceA.blocsLus() > blocsAvant);
            clientA.couperMicrophone(false);
            assertFalse(clientA.microphoneCoupe());
            sortieB.vider();
            assertTrue(sortieB.attendreBloc((byte) 0x11, 3_000L));
            assertTrue(sessionA.getPaquetsEnvoyes() > envoyesAvant);
            assertEquals(1, serveur.getAudio().nombreAppelsActifs());
            clientA.arreterAppelAudio();
            assertNull(clientA.appelAudioActif());
            assertFalse(sessionA.estActif());
            SessionAudio nouvelle = clientA.demarrerAppelAudio("karim", "appel-audio-2");
            clientA.couperMicrophone(true);
            assertTrue(nouvelle.estMicrophoneCoupe());
            clientA.arreterAppelAudio();
            SessionAudio reprise = clientA.demarrerAppelAudio("karim", "appel-audio-3");
            assertTrue(reprise.estMicrophoneCoupe());
            clientA.arreterAppelAudio();
            clientB.arreterAppelAudio();
        } finally {
            ValidationReseau.nettoyer(serveur, clientA, clientB);
        }
    }

    @Test
    void securiteEtNettoyageAudio() throws Exception {
        Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
        ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
        ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
        SupportAudioTest.CaptureAudioFactice sourceA = new SupportAudioTest.CaptureAudioFactice(0x11, 10L);
        SupportAudioTest.LectureAudioCapture sortieA = new SupportAudioTest.LectureAudioCapture();
        SupportAudioTest.CaptureAudioFactice sourceB = new SupportAudioTest.CaptureAudioFactice(0x22, 10L);
        SupportAudioTest.LectureAudioCapture sortieB = new SupportAudioTest.LectureAudioCapture();
        ClientServiceImpl clientA = null;
        ClientServiceImpl clientB = null;
        ClientServiceImpl clientSansAuth = null;
        ClientServiceImpl clientAudioHs = null;
        try {
            clientSansAuth = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
            final ClientServiceImpl sansAuth = clientSansAuth;
            clientSansAuth.connecter("localhost", serveur.getPort());
            ServiceClientException nonAuth = assertThrows(ServiceClientException.class,
                    () -> sansAuth.demarrerAppelAudio("karim", "appel-x"));
            assertEquals(CodeErreur.NON_AUTHENTIFIE, nonAuth.getCode());
            clientA = creerClient(ecouteurA, scellerAudio(sourceA, sortieA));
            clientB = creerClient(ecouteurB, scellerAudio(sourceB, sortieB));
            connecterInscrireAuthentifier(clientA, serveur, "Ahlam El Idrissi", "ahlam", "motdepasse1");
            connecterInscrireAuthentifier(clientB, serveur, "Karim Bennani", "karim", "motdepasse2");
            serveur.getAuthentification().inscrire("Utilisateur Hors Ligne", "horsligne", "motdepasse3");
            final ClientServiceImpl a = clientA;
            assertEquals(CodeErreur.APPEL_AUDIO_INVALIDE,
                    assertThrows(ServiceClientException.class, () -> a.demarrerAppelAudio("ahlam", "appel-self"))
                            .getCode());
            assertEquals(CodeErreur.APPEL_AUDIO_INVALIDE,
                    assertThrows(ServiceClientException.class, () -> a.demarrerAppelAudio("karim", "appel invalide!"))
                            .getCode());
            assertEquals(CodeErreur.DESTINATAIRE_INTROUVABLE,
                    assertThrows(ServiceClientException.class, () -> a.demarrerAppelAudio("inconnu", "appel-1"))
                            .getCode());
            assertEquals(CodeErreur.DESTINATAIRE_HORS_LIGNE,
                    assertThrows(ServiceClientException.class, () -> a.demarrerAppelAudio("horsligne", "appel-2"))
                            .getCode());
            SessionAudio sessionA = clientA.demarrerAppelAudio("karim", "appel-securise");
            SessionAudio sessionB = clientB.demarrerAppelAudio("ahlam", "appel-securise");
            assertTrue(sortieB.attendreBloc((byte) 0x11, 3_000L));
            assertTrue(sortieA.attendreBloc((byte) 0x22, 3_000L));
            sortieB.vider();
            byte[] faux = new byte[640];
            Arrays.fill(faux, (byte) 0x33);
            byte[] paquetForge = CodecPaquetAudio.encoder(new PaquetAudio("appel-securise", "ahlam", "mauvais-jeton",
                    99L, System.currentTimeMillis(), faux));
            SupportAudioTest.envoyerPaquets(serveur.getAudio().getPort(), paquetForge);
            assertTrue(sortieB.aucunBloc((byte) 0x33, 250L));
            assertEquals(1, serveur.getAudio().nombreAppelsActifs());
            clientA.envoyerSignalAppel("karim", "appel-securise", TypeSignalAppel.FIN, false);
            assertNotNull(ecouteurB.signaux.poll(2, TimeUnit.SECONDS));
            ServeurTestSupport.attendre(() -> serveur.getAudio().nombreAppelsActifs() == 0, 2_000L,
                    "appel audio termine apres FIN");
            clientA.arreterAppelAudio();
            clientB.arreterAppelAudio();
            SessionAudio sessionTerminee = clientA.demarrerAppelAudio("karim", "appel-deco");
            clientB.demarrerAppelAudio("ahlam", "appel-deco");
            assertEquals(1, serveur.getAudio().nombreAppelsActifs());
            clientA.deconnecter();
            assertFalse(sessionTerminee.estActif());
            assertNull(clientA.appelAudioActif());
            ServeurTestSupport.attendre(() -> serveur.getAudio().nombreAppelsActifs() == 0, 2_000L,
                    "appel audio termine apres deconnexion");
            clientB.arreterAppelAudio();
            clientAudioHs = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion(), null,
                    TlsSupport.contexteClientParDefaut(), (appelId, utilisateur, destinataire, hote, portAudio, jeton) -> {
                        throw new IOException("Peripherique indisponible");
                    });
            clientAudioHs.connecter("localhost", serveur.getPort());
            clientAudioHs.authentifier("ahlam", "motdepasse1");
            final ClientServiceImpl hs = clientAudioHs;
            assertEquals(CodeErreur.AUDIO_INDISPONIBLE,
                    assertThrows(ServiceClientException.class, () -> hs.demarrerAppelAudio("karim", "appel-hs"))
                            .getCode());
            assertNull(clientAudioHs.appelAudioActif());
        } finally {
            ValidationReseau.nettoyer(serveur, clientA, clientB, clientSansAuth, clientAudioHs);
        }
    }

    private static ClientServiceImpl creerClient(ServeurTestSupport.EcouteurTest ecouteur, FabriqueAudio fabrique) {
        return new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion(), ecouteur,
                TlsSupport.contexteClientParDefaut(), fabrique);
    }

    private static FabriqueAudio scellerAudio(SupportAudioTest.CaptureAudioFactice source,
                                              SupportAudioTest.LectureAudioCapture sortie) {
        return SupportAudioTest.fabrique(source, sortie);
    }

    private static void connecterInscrireAuthentifier(ClientServiceImpl client, Serveur serveur, String nomComplet,
                                                      String nom, String motDePasse) throws Exception {
        client.connecter("localhost", serveur.getPort());
        client.inscrire(nomComplet, nom, motDePasse);
        client.authentifier(nom, motDePasse);
    }
}
