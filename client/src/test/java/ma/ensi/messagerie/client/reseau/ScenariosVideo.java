package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.commun.protocole.CodeErreur;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.commun.service.SessionVideo;
import ma.ensi.messagerie.serveur.reseau.Serveur;

import static ma.ensi.messagerie.client.reseau.ValidationReseau.*;

final class ScenariosVideo {

    private ScenariosVideo() {
    }

    static void executerVideo() {
        titre("Preparation du canal video");
        executerVID01();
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

    private static void executerVID01() {
        executer("VID-01", "Preparation du canal video via PREPARER_VIDEO et CanalMedia", () -> {
            Serveur serveur = ServeurTestSupport.demarrer(ServeurTestSupport.configurationRapide());
            ServeurTestSupport.EcouteurTest ecouteurA = new ServeurTestSupport.EcouteurTest();
            ServeurTestSupport.EcouteurTest ecouteurB = new ServeurTestSupport.EcouteurTest();
            ClientServiceImpl clientA = null;
            ClientServiceImpl clientB = null;
            try {
                clientA = creerClient(ecouteurA, FabriqueAudio.systeme());
                clientB = creerClient(ecouteurB, FabriqueAudio.systeme());
                connecter(serveur, clientA, "Ahlam El Idrissi", "ahlam", "motdepasse1");
                connecter(serveur, clientB, "Karim Bennani", "karim", "motdepasse2");
                clientA.envoyerSignalAppel("karim", "appel-video-1",
                        ma.ensi.messagerie.commun.protocole.TypeSignalAppel.INVITATION, true);
                clientB.envoyerSignalAppel("ahlam", "appel-video-1",
                        ma.ensi.messagerie.commun.protocole.TypeSignalAppel.ACCEPTE, true);
                SessionVideo sessionA = clientA.demarrerAppelVideo("KARIM", "appel-video-1");
                verifier(sessionA != null, "session video creee");
                egal("appel-video-1", sessionA.getAppelId(), "appelId A");
                egal("karim", sessionA.getDestinataire(), "destinataire A");
                egal("ahlam", sessionA.getUtilisateur(), "utilisateur A");
                verifier(sessionA.estActif(), "session video active");
                egal(clientA.appelVideoActif(), sessionA, "appel video actif A");
                egal(1, serveur.getVideo().nombreAppelsActifs(), "un appel video actif cote serveur");
                verifier(serveur.getVideo().appelExiste("appel-video-1"), "appel video existe cote serveur");
                final ClientServiceImpl clientAInvoqueur = clientA;
                attendreErreur(CodeErreur.APPEL_VIDEO_INVALIDE,
                        () -> clientAInvoqueur.demarrerAppelVideo("ahlam", "appel-video-2"));
                clientA.arreterAppelVideo();
                verifier(!sessionA.estActif(), "session A video fermee");
                egal(clientA.appelVideoActif(), null, "appel video actif efface apres arret");
            } finally {
                nettoyer(serveur, clientA, clientB);
            }
        });
    }
}
