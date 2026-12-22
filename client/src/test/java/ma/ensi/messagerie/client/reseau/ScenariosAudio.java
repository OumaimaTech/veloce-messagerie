package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.CodecPaquetAudio;
import ma.ensi.messagerie.commun.protocole.ConfigurationAudio;
import ma.ensi.messagerie.commun.protocole.PaquetAudio;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.protocole.TypeSignalAppel;
import ma.ensi.messagerie.commun.service.SessionAudio;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import java.io.IOException;
import java.util.Arrays;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.attendre;
import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosAudio {

    private ScenariosAudio() {
    }

    static void executerAudio() {
        titre("Transmission reelle de la voix et microphone");
        executerAud01();
        executerAud02();
        executerAud03();
        executerAud04();
        executerAud05();
    }

    private static ClientServiceImpl creerClient(ServeurTestSupport.EcouteurTest ecouteur, FabriqueAudio fabrique) {
        return new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion(), ecouteur,
                TlsSupport.contexteClientParDefaut(), fabrique);
    }

    private static void connecter(Serveur serveur, ClientServiceImpl client, String nomComplet, String nom,
                                  String motDePasse) throws Exception {
        client.connecter("localhost", serveur.getPort());
        client.inscrire(nomComplet, nom, motDePasse);
        client.authentifier(nom, motDePasse);
    }

    private static void executerAud01() {
        executer("AUD-01", "Flux vocal bidirectionnel TCP chiffre en blocs PCM 16 kHz 16 bits mono 20 ms", () -> {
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
                egal(16_000f, ConfigurationAudio.FREQUENCE_ECHANTILLONNAGE, "frequence audio");
                egal(16, ConfigurationAudio.RESOLUTION_BITS, "resolution audio");
                egal(1, ConfigurationAudio.CANAUX, "canaux audio");
                verifier(ConfigurationAudio.SIGNE && !ConfigurationAudio.BIG_ENDIAN, "PCM signe petit-boutiste");
                egal(20, ConfigurationAudio.TAILLE_BLOC_MS, "taille bloc audio");
                egal(640, ConfigurationAudio.OCTETS_PAR_BLOC, "octets par bloc audio");
                clientA = creerClient(ecouteurA, SupportAudioTest.fabrique(sourceA, sortieA));
                clientB = creerClient(ecouteurB, SupportAudioTest.fabrique(sourceB, sortieB));
                connecter(serveur, clientA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                connecter(serveur, clientB, "Karim Bennani", "karim", "motdepasse2");
                SessionAudio sessionA = clientA.demarrerAppelAudio("KARIM", "appel-audio-1");
                SessionAudio sessionB = clientB.demarrerAppelAudio("ahlam", "appel-audio-1");
                verifier(sessionA != null && sessionB != null, "sessions audio creees");
                egal("appel-audio-1", sessionA.getAppelId(), "appelId A");
                egal("karim", sessionA.getDestinataire(), "destinataire A");
                egal("ahlam", sessionA.getUtilisateur(), "utilisateur A");
                egal("ahlam", sessionB.getDestinataire(), "destinataire B");
                egal("karim", sessionB.getUtilisateur(), "utilisateur B");
                verifier(sessionA.estActif() && sessionB.estActif(), "sessions actives");
                egal(sessionA, clientA.appelAudioActif(), "appel actif A");
                egal(sessionB, clientB.appelAudioActif(), "appel actif B");
                egal(1, serveur.getAudio().nombreAppelsActifs(), "un appel actif cote serveur");
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "B recoit la voix de A");
                verifier(sortieA.attendreBloc((byte) 0x22, 3_000L), "A recoit la voix de B");
                verifier(sessionA.getPaquetsEnvoyes() > 0L && sessionB.getPaquetsEnvoyes() > 0L, "paquets envoyes");
                verifier(sessionA.getPaquetsRecus() > 0L && sessionB.getPaquetsRecus() > 0L, "paquets recus");
                verifier(sourceA.blocsLus() > 0L && sourceB.blocsLus() > 0L, "microphones lus");
                clientA.arreterAppelAudio();
                verifier(clientA.appelAudioActif() == null, "appel actif efface apres arret");
                verifier(!sessionA.estActif(), "session A fermee");
                clientB.arreterAppelAudio();
                verifier(!sessionB.estActif(), "session B fermee");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerAud02() {
        executer("AUD-02", "Coupure et retablissement du microphone sans arreter la lecture", () -> {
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
                clientA = creerClient(ecouteurA, SupportAudioTest.fabrique(sourceA, sortieA));
                clientB = creerClient(ecouteurB, SupportAudioTest.fabrique(sourceB, sortieB));
                connecter(serveur, clientA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                connecter(serveur, clientB, "Karim Bennani", "karim", "motdepasse2");
                SessionAudio sessionA = clientA.demarrerAppelAudio("karim", "appel-mute");
                SessionAudio sessionB = clientB.demarrerAppelAudio("ahlam", "appel-mute");
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "flux initial A vers B");
                verifier(sortieA.attendreBloc((byte) 0x22, 3_000L), "flux initial B vers A");
                clientA.couperMicrophone(true);
                verifier(clientA.microphoneCoupe(), "etat micro coupe cote client");
                verifier(sessionA.estMicrophoneCoupe(), "etat micro coupe cote session");
                Thread.sleep(120L);
                sortieB.vider();
                long envoyesAvant = sessionA.getPaquetsEnvoyes();
                long blocsAvant = sourceA.blocsLus();
                verifier(sortieB.aucunBloc((byte) 0x11, 250L), "aucun paquet vocal de A pendant la coupure");
                egal(envoyesAvant, sessionA.getPaquetsEnvoyes(), "aucun paquet envoye pendant la coupure");
                verifier(sourceA.blocsLus() > blocsAvant, "microphone toujours capture sans emission");
                sortieA.vider();
                verifier(sortieA.attendreBloc((byte) 0x22, 3_000L), "B continue d'etre entendu par A");
                clientA.couperMicrophone(false);
                verifier(!clientA.microphoneCoupe() && !sessionA.estMicrophoneCoupe(), "micro retabli");
                sortieB.vider();
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "flux A vers B retabli");
                verifier(sessionA.getPaquetsEnvoyes() > envoyesAvant, "paquets envoyes a la reprise");
                clientA.arreterAppelAudio();
                verifier(clientB.appelAudioActif() != null, "session B inchangee");
                clientA.couperMicrophone(true);
                SessionAudio nouvelle = clientA.demarrerAppelAudio("karim", "appel-mute-2");
                verifier(nouvelle.estMicrophoneCoupe(), "preference de coupure appliquee a un nouvel appel");
                clientA.arreterAppelAudio();
                clientA.couperMicrophone(false);
                SessionAudio reprise = clientA.demarrerAppelAudio("karim", "appel-mute-3");
                verifier(!reprise.estMicrophoneCoupe(), "micro actif pour le nouvel appel");
                clientA.arreterAppelAudio();
                clientB.arreterAppelAudio();
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerAud03() {
        executer("AUD-03", "Erreurs de preparation audio et remplacement du peripherique", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            SupportAudioTest.CaptureAudioFactice sourceA = new SupportAudioTest.CaptureAudioFactice(0x11, 10L);
            SupportAudioTest.LectureAudioCapture sortieA = new SupportAudioTest.LectureAudioCapture();
            SupportAudioTest.CaptureAudioFactice sourceB = new SupportAudioTest.CaptureAudioFactice(0x22, 10L);
            SupportAudioTest.LectureAudioCapture sortieB = new SupportAudioTest.LectureAudioCapture();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            ClientServiceImpl sansAuth = null;
            ClientServiceImpl audioHs = null;
            try {
                serveur.getAuthentification().inscrire("Utilisateur Hors Ligne", "horsligne", "motdepasse3");
                sansAuth = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion());
                sansAuth.connecter("localhost", serveur.getPort());
                final ClientServiceImpl na = sansAuth;
                attendreErreur(CodeErreur.NON_AUTHENTIFIE, () -> na.demarrerAppelAudio("karim", "appel-x"));
                clientA = creerClient(ecouteurA, SupportAudioTest.fabrique(sourceA, sortieA));
                clientB = creerClient(ecouteurB, SupportAudioTest.fabrique(sourceB, sortieB));
                connecter(serveur, clientA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                connecter(serveur, clientB, "Karim Bennani", "karim", "motdepasse2");
                final ClientServiceImpl a = clientA;
                attendreErreur(CodeErreur.APPEL_AUDIO_INVALIDE, () -> a.demarrerAppelAudio("ahlam", "appel-self"));
                attendreErreur(CodeErreur.APPEL_AUDIO_INVALIDE, () -> a.demarrerAppelAudio("karim", "appel invalide!"));
                attendreErreur(CodeErreur.APPEL_AUDIO_INVALIDE, () -> a.demarrerAppelAudio("karim", "   "));
                attendreErreur(CodeErreur.APPEL_AUDIO_INVALIDE, () -> a.demarrerAppelAudio("ab", "appel-1"));
                attendreErreur(CodeErreur.APPEL_AUDIO_INVALIDE, () -> a.demarrerAppelAudio(null, "appel-1"));
                attendreErreur(CodeErreur.DESTINATAIRE_INTROUVABLE, () -> a.demarrerAppelAudio("inconnu", "appel-1"));
                attendreErreur(CodeErreur.DESTINATAIRE_HORS_LIGNE,
                        () -> a.demarrerAppelAudio("horsligne", "appel-2"));
                verifier(clientA.appelAudioActif() == null, "aucun appel actif apres erreurs");
                SessionAudio premiere = clientA.demarrerAppelAudio("karim", "appel-remplace-1");
                SessionAudio seconde = clientA.demarrerAppelAudio("karim", "appel-remplace-2");
                verifier(!premiere.estActif(), "ancien appel ferme lors du remplacement");
                verifier(seconde.estActif() && seconde == clientA.appelAudioActif(), "nouvel appel actif");
                clientA.arreterAppelAudio();
                audioHs = new ClientServiceImpl(ServeurTestSupport.configurationSansReconnexion(), null,
                        TlsSupport.contexteClientParDefaut(),
                        (appelId, utilisateur, destinataire, hote, portAudio, jeton) -> {
                            throw new IOException("Peripherique audio absent");
                        });
                audioHs.connecter("localhost", serveur.getPort());
                audioHs.authentifier("ahlam", "motdepasse1");
                final ClientServiceImpl hs = audioHs;
                attendreErreur(CodeErreur.AUDIO_INDISPONIBLE, () -> hs.demarrerAppelAudio("karim", "appel-hs"));
                verifier(clientAudioAbsent(audioHs), "aucun appel actif en cas de peripherique absent");
            } finally {
                nettoyer(serveur, clientA, clientB, sansAuth, audioHs);
            }
        });
    }

    private static boolean clientAudioAbsent(ClientServiceImpl client) {
        return client.appelAudioActif() == null;
    }

    private static void executerAud04() {
        executer("AUD-04", "Securite TCP : paquet forge avec mauvais jeton ignore par le serveur", () -> {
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
                clientA = creerClient(ecouteurA, SupportAudioTest.fabrique(sourceA, sortieA));
                clientB = creerClient(ecouteurB, SupportAudioTest.fabrique(sourceB, sortieB));
                connecter(serveur, clientA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                connecter(serveur, clientB, "Karim Bennani", "karim", "motdepasse2");
                SessionAudio sessionA = clientA.demarrerAppelAudio("karim", "appel-securise");
                SessionAudio sessionB = clientB.demarrerAppelAudio("ahlam", "appel-securise");
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "flux legitime A vers B");
                verifier(sortieA.attendreBloc((byte) 0x22, 3_000L), "flux legitime B vers A");
                sortieB.vider();
                byte[] faux = new byte[ConfigurationAudio.OCTETS_PAR_BLOC];
                Arrays.fill(faux, (byte) 0x33);
                byte[] mauvaisJeton = CodecPaquetAudio.encoder(new PaquetAudio("appel-securise", "ahlam",
                        "jeton-forge", 99L, System.currentTimeMillis(), faux));
                byte[] paquetAltere = mauvaisJeton.clone();
                paquetAltere[paquetAltere.length - 5] ^= 0x7F;
                int portAudio = serveur.getAudio().getPort();
                SupportAudioTest.envoyerPaquets(portAudio, mauvaisJeton, paquetAltere, new byte[]{1, 2, 3, 4}, new byte[]{9});
                verifier(sortieB.aucunBloc((byte) 0x33, 250L), "paquets forges non relayes");
                Thread.sleep(150L);
                verifier(sessionA.estActif() && sessionB.estActif(), "appel legitimate toujours actif");
                sortieB.vider();
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "flux legitimate toujours relaye");
                clientA.arreterAppelAudio();
                clientB.arreterAppelAudio();
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }

    private static void executerAud05() {
        executer("AUD-05", "Nettoyage audio : signal FIN, deconnexion, remplacement de session", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA1 = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurA2 = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            SupportAudioTest.CaptureAudioFactice sourceA1 = new SupportAudioTest.CaptureAudioFactice(0x11, 10L);
            SupportAudioTest.LectureAudioCapture sortieA1 = new SupportAudioTest.LectureAudioCapture();
            SupportAudioTest.CaptureAudioFactice sourceA2 = new SupportAudioTest.CaptureAudioFactice(0x44, 10L);
            SupportAudioTest.LectureAudioCapture sortieA2 = new SupportAudioTest.LectureAudioCapture();
            SupportAudioTest.CaptureAudioFactice sourceB = new SupportAudioTest.CaptureAudioFactice(0x22, 10L);
            SupportAudioTest.LectureAudioCapture sortieB = new SupportAudioTest.LectureAudioCapture();
            ClientServiceImpl clientA1 = null;
            ClientServiceImpl clientA2 = null;
            ClientServiceImpl clientB = null;
            try {
                clientA1 = creerClient(ecouteurA1, SupportAudioTest.fabrique(sourceA1, sortieA1));
                clientA2 = creerClient(ecouteurA2, SupportAudioTest.fabrique(sourceA2, sortieA2));
                clientB = creerClient(ecouteurB, SupportAudioTest.fabrique(sourceB, sortieB));
                connecter(serveur, clientA1, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                connecter(serveur, clientB, "Karim Bennani", "karim", "motdepasse2");
                SessionAudio sessionA = clientA1.demarrerAppelAudio("karim", "appel-fin");
                SessionAudio sessionB = clientB.demarrerAppelAudio("ahlam", "appel-fin");
                verifier(sortieB.attendreBloc((byte) 0x11, 3_000L), "flux avant FIN");
                egal(1, serveur.getAudio().nombreAppelsActifs(), "appel actif avant FIN");
                clientA1.envoyerSignalAppel("karim", "appel-fin", TypeSignalAppel.FIN, false);
                verifier(recevoir(ecouteurB.signaux, 2_000L, "signal FIN") != null, "signal FIN transmis");
                attendre(() -> serveur.getAudio().nombreAppelsActifs() == 0, 2_000L, "appel supprime apres FIN");
                clientA1.arreterAppelAudio();
                clientB.arreterAppelAudio();
                verifier(!sessionA.estActif() && !sessionB.estActif(), "sessions locales fermees");
                SessionAudio sessionDeco = clientA1.demarrerAppelAudio("karim", "appel-deco");
                clientB.demarrerAppelAudio("ahlam", "appel-deco");
                egal(1, serveur.getAudio().nombreAppelsActifs(), "appel actif avant deconnexion");
                clientA1.deconnecter();
                verifier(!sessionDeco.estActif() && clientA1.appelAudioActif() == null,
                        "audio client ferme a la deconnexion");
                attendre(() -> serveur.getAudio().nombreAppelsActifs() == 0, 2_000L,
                        "appel serveur supprime a la deconnexion");
                clientB.arreterAppelAudio();
                clientA2.connecter("localhost", serveur.getPort());
                clientA2.authentifier("ahlam", "motdepasse1");
                recevoir(ecouteurA2.connexions, 2_000L, "onConnexion A2");
                clientA1.connecter("localhost", serveur.getPort());
                clientA1.authentifier("ahlam", "motdepasse1");
                recevoir(ecouteurA1.connexions, 2_000L, "onConnexion A1");
                clientA1.demarrerAppelAudio("karim", "appel-session-1");
                clientB.demarrerAppelAudio("ahlam", "appel-session-1");
                egal(1, serveur.getAudio().nombreAppelsActifs(), "appel actif avant remplacement");
                SessionAudio sessionRemplacee = clientA1.appelAudioActif();
                clientA2.deconnecter();
                clientA2.connecter("localhost", serveur.getPort());
                clientA2.authentifier("ahlam", "motdepasse1");
                attendre(() -> serveur.getAudio().nombreAppelsActifs() == 0, 2_000L,
                        "appel supprime lors du remplacement de session");
                verifier(sessionRemplacee != null && !sessionRemplacee.estActif(),
                        "audio de l'ancienne session ferme");
                clientB.arreterAppelAudio();
            } finally {
                nettoyer(serveur, clientA1, clientA2, clientB);
            }
        });
    }
}
