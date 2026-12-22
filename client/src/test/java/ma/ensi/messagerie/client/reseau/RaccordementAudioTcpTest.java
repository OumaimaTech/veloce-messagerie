package ma.ensi.messagerie.client.reseau;

import ma.ensi.messagerie.audio.*;
import ma.ensi.messagerie.commun.protocole.TlsSupport;
import ma.ensi.messagerie.serveur.reseau.Serveur;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static ma.ensi.messagerie.client.reseau.ServeurTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

/** Deux clients et le relais TCP réel. Seuls les périphériques sont remplacés. */
class RaccordementAudioTcpTest {
    static final class Micro extends CaptureAudio {
        final byte valeur;
        volatile boolean actif;
        final AtomicInteger ouvertures = new AtomicInteger();

        Micro(byte valeur) { this.valeur = valeur; }
        @Override public void demarrer() { ouvertures.incrementAndGet(); actif = true; }
        @Override public void arreter() { actif = false; }
        @Override public boolean estActif() { return actif; }
        @Override public int lire(byte[] bloc) {
            LockSupport.parkNanos(20_000_000L);
            Arrays.fill(bloc, valeur);
            return bloc.length;
        }
    }

    static final class Sortie extends LectureAudio {
        final byte attendu;
        final AtomicInteger recus = new AtomicInteger();
        volatile boolean ouverte;

        Sortie(byte attendu) { this.attendu = attendu; }
        @Override public void demarrer() { ouverte = true; }
        @Override public void close() { ouverte = false; }
        @Override public int ecrire(byte[] bloc, int n) {
            if (ouverte && n == ConfigurationAudio.OCTETS_PAR_BLOC && bloc[0] == attendu)
                recus.incrementAndGet();
            return n;
        }
    }

    private ClientServiceImpl client(Micro micro, Sortie sortie) {
        FabriqueAudio fabrique = FabriqueAudio.systeme(message -> fail(message),
                () -> new GestionnaireAudio(micro, sortie) {});
        return new ClientServiceImpl(configurationSansReconnexion(), new EcouteurTest(),
                TlsSupport.contexteClientParDefaut(), fabrique);
    }

    private void connecter(ClientServiceImpl client, Serveur serveur, String nom) throws Exception {
        client.connecter("localhost", serveur.getPort());
        client.inscrire(nom + " Test", nom, "testAudio123");
        client.authentifier(nom, "testAudio123");
    }

    @Test @Timeout(25)
    void ecouteMicroCoupePuisConversationEtLiberation() throws Exception {
        Micro a = new Micro((byte) 11), b = new Micro((byte) 22);
        Sortie hautA = new Sortie(b.valeur), hautB = new Sortie(a.valeur);
        try (var serveur = demarrer(configurationRapide());
             var alice = client(a, hautA); var bob = client(b, hautB)) {
            connecter(alice, serveur, "alice");
            connecter(bob, serveur, "bobby");
            alice.couperMicrophone(true);
            alice.demarrerAppelAudio("bobby", "test-tcp");
            bob.demarrerAppelAudio("alice", "test-tcp");
            attendre(() -> hautA.recus.get() >= 3, 3000, "Ecoute avec micro coupe");
            assertEquals(0, a.ouvertures.get());
            assertEquals(0, hautB.recus.get());

            alice.couperMicrophone(false);
            attendre(() -> hautB.recus.get() >= 3, 3000, "Emission apres activation");
            alice.couperMicrophone(true);
            attendre(() -> !a.actif, 3000, "Micro libere");
            int avant = hautA.recus.get();
            attendre(() -> hautA.recus.get() > avant, 3000, "Ecoute maintenue");
            int recus = hautB.recus.get();
            alice.couperMicrophone(false);
            attendre(() -> hautB.recus.get() >= recus + 3, 3000, "Reprise");
            assertEquals(2, a.ouvertures.get());
            alice.arreterAppelAudio();
            bob.arreterAppelAudio();
        }
        assertFalse(a.actif || b.actif || hautA.ouverte || hautB.ouverte);
    }
}
