package ma.ensi.messagerie.messagerie.modele;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ModeleTest {

    @Test
    void pseudoInvalideRefuse() {
        assertThrows(IllegalArgumentException.class, () -> new Utilisateur("ab"));
        assertThrows(IllegalArgumentException.class, () -> new Utilisateur("avec espace"));
        assertThrows(IllegalArgumentException.class, () -> new Utilisateur("a:b:c"));
        assertEquals("loubna", new Utilisateur("loubna").getNomAffiche());
    }

    @Test
    void numeroDeTelephoneAccepte() {
        Utilisateur u = new Utilisateur("+212612345678", "Loubna");
        assertEquals("+212612345678", u.getPseudo());
        assertThrows(IllegalArgumentException.class, () -> new Utilisateur("++212612345678"));
        Conversation c = Conversation.privee("+212612345678", "+212600000001");
        assertEquals("+212600000001", c.titrePour("+212612345678"));
    }

    @Test
    void idPriveeIndependantDeLOrdre() {
        assertEquals(Conversation.idPrivee("loubna", "ahlam"), Conversation.idPrivee("ahlam", "loubna"));
        Conversation c = Conversation.privee("loubna", "ahlam");
        assertEquals("ahlam", c.titrePour("loubna"));
        assertFalse(c.estGroupe());
    }

    @Test
    void conversationAvecSoiMemeRefusee() {
        assertThrows(IllegalArgumentException.class, () -> Conversation.privee("loubna", "loubna"));
    }

    @Test
    void groupeContientSonCreateur() {
        Conversation g = Conversation.groupe("  Projet  ", "loubna", Set.of("ahlam"));
        assertTrue(g.estMembre("loubna"));
        assertTrue(g.estAdministrateur("loubna"));
        assertEquals("Projet", g.getNom());
        assertThrows(IllegalArgumentException.class, () -> Conversation.groupe(" ", "loubna", Set.of("ahlam")));
    }

    @Test
    void messageVideOuTropLongRefuse() {
        assertThrows(IllegalArgumentException.class, () -> Message.nouveau("c", "loubna", "   ", null));
        assertThrows(IllegalArgumentException.class,
                () -> Message.nouveau("c", "loubna", "x".repeat(Message.LONGUEUR_MAX + 1), null));
        PieceJointe pj = new PieceJointe("photo.png", "image/png", new byte[]{1, 2, 3});
        Message m = Message.nouveau("c", "loubna", "", pj);
        assertTrue(m.aPieceJointe());
        assertTrue(pj.estImage());
    }

    @Test
    void statutAvanceSeulement() {
        assertTrue(StatutMessage.ENVOYE.estAvant(StatutMessage.LIVRE));
        assertFalse(StatutMessage.LU.estAvant(StatutMessage.LIVRE));
        assertEquals(StatutMessage.LIVRE, StatutMessage.min(StatutMessage.LU, StatutMessage.LIVRE));
    }

    @Test
    void pieceJointeProtegee() {
        byte[] octets = {1, 2, 3};
        PieceJointe pj = new PieceJointe("a.bin", null, octets);
        octets[0] = 9;
        assertEquals(1, pj.getDonnees()[0]);
        assertEquals("application/octet-stream", pj.getTypeMime());
        assertThrows(IllegalArgumentException.class, () -> new PieceJointe("vide", null, new byte[0]));
    }
}
