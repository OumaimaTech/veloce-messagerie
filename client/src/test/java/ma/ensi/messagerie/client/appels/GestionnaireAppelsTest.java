package ma.ensi.messagerie.client.appels;

import ma.ensi.messagerie.client.facade.*;
import ma.ensi.messagerie.commun.media.CanalMedia;
import ma.ensi.messagerie.commun.protocole.*;
import ma.ensi.messagerie.commun.service.*;
import ma.ensi.messagerie.serveur.video.ServeurVideo;
import ma.ensi.messagerie.video.FabriqueSessionVideo;
import org.junit.jupiter.api.*;

import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.util.concurrent.*;
import static ma.ensi.messagerie.client.appels.EtatAppel.*;
import static ma.ensi.messagerie.commun.protocole.TypeSignalAppel.*;
import static org.junit.jupiter.api.Assertions.*;

class GestionnaireAppelsTest implements EcouteurFacade {
    private final BlockingQueue<String> actions = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> ecran = new LinkedBlockingQueue<>();
    private final CountDownLatch imageLocale = new CountDownLatch(1);
    private final ServeurVideo relais = new ServeurVideo(0);
    private GestionnaireAppels appels;
    private ClientListener ecouteur;

    private final ClientService client = (ClientService) Proxy.newProxyInstance(
            ClientService.class.getClassLoader(), new Class<?>[]{ClientService.class}, (objet, methode, args) -> {
                switch (methode.getName()) {
                    case "nomUtilisateurCourant": return "alice";
                    case "ajouterEcouteur": ecouteur = (ClientListener) args[0]; break;
                    case "retirerEcouteur": ecouteur = null; break;
                    case "envoyerSignalAppel":
                        actions.add(Thread.currentThread().getName() + " " + args[2] + " " + args[0] + " " + args[3]);
                        break;
                    case "demarrerAppelAudio": actions.add("audio"); break;
                    case "arreterAppelAudio": actions.add("arrêt"); break;
                    case "preparerCanalVideo":
                        String id = (String) args[1];
                        return new CanalMedia("127.0.0.1", relais.getPort(),
                                relais.creerOuObtenirAppel(id, "alice", "bob"), id, "alice", "bob");
                    case "couperMicrophone": break;
                    default: throw new AssertionError(methode);
                }
                return null;
            });

    @Override public void onAppelEntrant(InfoAppel a) { ecran.add("entrant"); }
    @Override public void onAppelAccepte(InfoAppel a) { ecran.add("accepté"); }
    @Override public void onAppelRefuse(InfoAppel a) { ecran.add("refusé"); }
    @Override public void onAppelTermine(String id) { ecran.add("fin"); }
    @Override public void onImageVideoLocale(BufferedImage image) { imageLocale.countDown(); }

    @BeforeEach void ouvrir() { appels = new GestionnaireAppels(client, FabriqueSessionVideo.factice(), this); }
    @AfterEach void fermer() { appels.close(); relais.close(); }

    private void signal(String id, TypeSignalAppel type) {
        ecouteur.onSignalAppel(new DonneesSignalAppel(id, type, "bob", "alice", false, 1));
    }
    private void action(String nom) throws Exception { assertEquals(nom, actions.poll(3, TimeUnit.SECONDS)); }

    @Test void occupeSansDeuxiemeFenetre() throws Exception {
        signal("appel1", INVITATION);
        assertEquals(ENTRANT, appels.etat());
        assertEquals("entrant", ecran.poll());
        ecouteur.onSignalAppel(new DonneesSignalAppel("appel2", INVITATION, "carla", "alice", true, 1));
        action("appels REFUSE carla true");
        assertTrue(ecran.isEmpty());
        assertThrows(IllegalStateException.class, () -> appels.appeler("carla", false));
        appels.accepter("appel1");
        action("appels ACCEPTE bob false");
        action("audio");
        assertEquals(EN_COURS, appels.etat());
        signal("appel1", FIN);
        action("arrêt");
        assertEquals(LIBRE, appels.etat());
    }

    @Test void sansReponseFinEtAcceptationTardiveIgnoree() throws Exception {
        assertEquals(30000, GestionnaireAppels.DELAI_SONNERIE_MS);
        appels.close();
        appels = new GestionnaireAppels(client, FabriqueSessionVideo.factice(), this, 100);
        InfoAppel a = appels.appeler("bob", false);
        action("appels INVITATION bob false");
        action("arrêt");
        action("appels FIN bob false");
        assertEquals("fin", ecran.poll(1, TimeUnit.SECONDS));
        signal(a.id(), ACCEPTE);
        assertEquals(LIBRE, appels.etat());
        assertTrue(actions.isEmpty());
    }

    @Test void refusSansDemarrageAudio() throws Exception {
        var a = appels.appeler("bob", false);
        assertEquals(SORTANT, appels.etat());
        action("appels INVITATION bob false");
        signal(a.id(), REFUSE);
        action("arrêt");
        assertEquals("refusé", ecran.poll());
        assertEquals("fin", ecran.poll());
        assertEquals(LIBRE, appels.etat());
    }

    @Test void deconnexionEtFermeture() throws Exception {
        String id = appels.appeler("bob", false).id();
        action("appels INVITATION bob false");
        signal(id, ACCEPTE);
        action("audio");
        assertEquals("accepté", ecran.poll());
        ecouteur.onDeconnexion(CodeErreur.CONNEXION_PERDUE, "perte réseau");
        action("arrêt");
        assertEquals("fin", ecran.poll());
        appels.close();
        assertNull(ecouteur);
        assertEquals(FERME, appels.etat());
        assertThrows(IllegalStateException.class, () -> appels.appeler("bob", true));
    }

    @Test void videoEtAudioApresAcceptation() throws Exception {
        relais.demarrer();
        var a = appels.appeler("bob", true);
        action("appels INVITATION bob true");
        ecouteur.onSignalAppel(new DonneesSignalAppel(a.id(), ACCEPTE, "bob", "alice", true, 1));
        action("audio");
        assertTrue(imageLocale.await(4, TimeUnit.SECONDS));
        appels.raccrocher(a.id());
        action("arrêt");
        action("appels FIN bob true");
    }
}
