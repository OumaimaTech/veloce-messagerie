package ma.ensi.messagerie.client.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojisTest {

    @Test
    void unEmojiComposeResteEntier() {
        assertEquals(List.of("a", "👍🏽", "👨‍👩‍👧", "é"), Emojis.decouper("a👍🏽👨‍👩‍👧é"));
    }

    @Test
    void lesChiffresEtLesSignesDeLInterfaceRestentDuTexte() {
        for (String s : List.of("1", "#", "é", "✓", "★", "▶")) assertTrue(Emojis.image(s).isEmpty(), s);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void unEmojiEstDessineEnCouleur() {
        var pixels = Emojis.image("❤").orElseThrow().getPixelReader();
        var milieu = pixels.getColor(36, 40);
        assertTrue(milieu.getRed() > 0.6 && milieu.getGreen() < 0.4, milieu.toString());
    }
}
