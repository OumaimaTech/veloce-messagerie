package ma.ensi.messagerie.serveur.video;

import ma.ensi.messagerie.commun.video.CodecPaquetVideo;
import ma.ensi.messagerie.commun.video.PaquetVideo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import ma.ensi.messagerie.commun.video.FluxVideoTcp;
import java.net.Socket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServeurVideoTest {

    private static final String APPEL = "appel-video-1";
    private static final long ATTENTE_COURTE_MS = 250L;

    private final java.util.Map<Socket, FluxVideoTcp> sockets = new java.util.HashMap<>();
    private ServeurVideo serveur;

    @BeforeEach
    void demarrer() {
        serveur = new ServeurVideo(0);
        serveur.demarrer();
    }

    @AfterEach
    void arreter() {
        serveur.arreter();
        sockets.values().forEach(FluxVideoTcp::close);
    }

    private Socket client() throws IOException {
        Socket socket = new Socket("127.0.0.1", serveur.getPort());
        socket.setSoTimeout((int) ATTENTE_COURTE_MS);
        sockets.put(socket, new FluxVideoTcp(socket));
        return socket;
    }

    private static byte[] fragment(String expediteur, String jeton, int numero) {
        byte[] jpeg = new byte[600];
        Arrays.fill(jpeg, (byte) numero);
        return CodecPaquetVideo.encoder(new PaquetVideo(APPEL, expediteur, jeton, numero, 0, 1, numero, jpeg));
    }

    private static byte[] maintien(String expediteur, String jeton) {
        return CodecPaquetVideo.encoder(PaquetVideo.maintien(APPEL, expediteur, jeton, 0, 0L));
    }

    private void recuDe(Socket socket, byte[] paquet) throws Exception {
        sockets.get(socket).envoyer(paquet);
        if (paquet.length < 10) return;
        var h = CodecPaquetVideo.lireEntete(paquet, 0, paquet.length);
        if (h.estMaintien()) {
            for (int i = 0; i < 100 && !serveur.associe(h.appelId(), h.expediteur(), socket.getLocalPort()); i++) {
                Thread.sleep(5);
            }
            assertTrue(serveur.associe(h.appelId(), h.expediteur(), socket.getLocalPort()));
        }
    }

    private byte[] recevoir(Socket socket) throws IOException {
        try {
            return sockets.get(socket).lire();
        } catch (SocketTimeoutException e) {
            return null;
        }
    }

    @Test
    void relaisADeuxParLeReseau() throws Exception {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        Socket alice = client();
        Socket bob = client();
        byte[] image = fragment("alice", jeton, 1);
        recuDe(bob, maintien("bob", jeton));
        recuDe(alice, image);
        byte[] recu = recevoir(bob);

        assertNotNull(recu, "Bob doit recevoir l'image d'Alice");
        assertArrayEquals(image, recu);
        assertNull(recevoir(alice), "le relais ne renvoie pas un paquet a son expediteur");
    }

    @Test
    void relaisATroisEnvoieATousLesAutres() throws Exception {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        assertTrue(serveur.ajouterParticipant(APPEL, "carla"));
        Socket alice = client();
        Socket bob = client();
        Socket carla = client();
        recuDe(bob, maintien("bob", jeton));
        recuDe(carla, maintien("carla", jeton));

        byte[] image = fragment("alice", jeton, 2);
        recuDe(alice, image);

        assertArrayEquals(image, recevoir(bob));
        assertArrayEquals(image, recevoir(carla));
        assertNull(recevoir(alice));
    }

    @Test
    void paquetsDIntrusIgnores() throws Exception {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        Socket bob = client();
        Socket intrus = client();
        recuDe(bob, maintien("bob", jeton));

        recuDe(intrus, fragment("alice", "f".repeat(64), 3));     // mauvais jeton
        recuDe(intrus, fragment("mallory", jeton, 4));             // pas participant
        recuDe(intrus, new byte[]{1, 2, 3, 4, 5, 6, 7, 8});        // n'importe quoi
        byte[] autreAppel = CodecPaquetVideo.encoder(new PaquetVideo("autre-appel", "alice", jeton, 5, 0, 1, 5L,
                new byte[100]));
        recuDe(intrus, autreAppel);                                // appel inconnu

        assertNull(recevoir(bob), "aucun paquet d'intrus ne doit etre relaye");

        Socket alice = client();
        byte[] valide = fragment("alice", jeton, 6);
        recuDe(alice, valide);
        assertArrayEquals(valide, recevoir(bob), "le relais fonctionne toujours apres les intrus");
    }

    @Test
    void maintienEnregistreLAdresseSansEtreRelaye() throws Exception {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        Socket alice = client();
        Socket bob = client();
        recuDe(bob, maintien("bob", jeton));

        recuDe(alice, maintien("alice", jeton));

        assertNull(recevoir(bob));
    }

    @Test
    void nouvelleAdresseRemplaceLAncienne() throws Exception {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        Socket alice = client();
        Socket ancienneBob = client();
        Socket nouvelleBob = client();
        recuDe(ancienneBob, maintien("bob", jeton));
        recuDe(nouvelleBob, maintien("bob", jeton));

        byte[] image = fragment("alice", jeton, 7);
        recuDe(alice, image);

        assertArrayEquals(image, recevoir(nouvelleBob));
        assertNull(recevoir(ancienneBob));
    }

    @Test
    void finDAppelArreteLeRelais() throws Exception {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        Socket alice = client();
        Socket bob = client();
        recuDe(bob, maintien("bob", jeton));

        assertTrue(serveur.terminerAppel(APPEL));
        recuDe(alice, fragment("alice", jeton, 8));

        assertNull(recevoir(bob));
        assertFalse(serveur.appelExiste(APPEL));
        assertFalse(serveur.terminerAppel(APPEL));
    }

    @Test
    void deconnexionTermineUnAppelADeuxMaisPasUneReunion() throws Exception {
        serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        String jetonReunion = serveur.creerOuObtenirAppel("reunion", "alice", "bob");
        serveur.ajouterParticipant("reunion", "carla");

        serveur.terminerAppelsDe("bob");

        assertFalse(serveur.appelExiste(APPEL));
        assertTrue(serveur.appelExiste("reunion"));
        assertEquals(1, serveur.nombreAppelsActifs());

        Socket alice = client();
        Socket bob = client();
        Socket carla = client();
        byte[] maintienBob = CodecPaquetVideo.encoder(PaquetVideo.maintien("reunion", "bob", jetonReunion, 0, 0L));
        byte[] maintienCarla = CodecPaquetVideo.encoder(PaquetVideo.maintien("reunion", "carla", jetonReunion, 0, 0L));
        sockets.get(bob).envoyer(maintienBob);
        recuDe(carla, maintienCarla);
        byte[] image = CodecPaquetVideo.encoder(new PaquetVideo("reunion", "alice", jetonReunion, 1, 0, 1, 1L,
                new byte[100]));
        recuDe(alice, image);

        assertArrayEquals(image, recevoir(carla));
        assertNull(recevoir(bob), "Bob a quitte la reunion");
    }

    @Test
    void creerOuObtenirAppelEstIdempotentEtProtegeLIdentifiant() {
        String jeton = serveur.creerOuObtenirAppel(APPEL, "alice", "bob");

        assertEquals(64, jeton.length());
        assertEquals(jeton, serveur.creerOuObtenirAppel(APPEL, "bob", "alice"));
        assertThrows(IllegalArgumentException.class, () -> serveur.creerOuObtenirAppel(APPEL, "alice", "mallory"));
        assertThrows(IllegalArgumentException.class, () -> serveur.creerOuObtenirAppel(APPEL, "alice", "alice"));
        assertThrows(IllegalArgumentException.class, () -> serveur.creerOuObtenirAppel(" ", "alice", "bob"));
        assertNotEquals(jeton, serveur.creerOuObtenirAppel("autre", "alice", "bob"));
        assertFalse(serveur.ajouterParticipant("inconnu", "carla"));
        assertFalse(serveur.retirerParticipant(APPEL, "carla"));
    }

    @Test
    void cycleDeVie() {
        assertTrue(serveur.estDemarre());
        assertTrue(serveur.getPort() > 0);
        assertThrows(IllegalStateException.class, serveur::demarrer);
        assertThrows(IllegalArgumentException.class, () -> new ServeurVideo(70_000));

        serveur.creerOuObtenirAppel(APPEL, "alice", "bob");
        serveur.arreter();
        serveur.arreter();

        assertFalse(serveur.estDemarre());
        assertEquals(0, serveur.nombreAppelsActifs());
    }
}
