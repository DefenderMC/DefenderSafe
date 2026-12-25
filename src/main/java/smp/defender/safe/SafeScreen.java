package smp.defender.safe;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import smp.defender.common.Canvas;

/** Draws the keypad. */
final class SafeScreen extends Canvas {
    private static final Key TITLE = Key.key("stalin", "safe_l1"), SUB = Key.key("stalin", "safe_l2"), STRIP = Key.key("stalin", "safe_l3"), DIGIT = Key.key("stalin", "safe_l4");
    private static final TextColor WHITE = TextColor.color(0xFFFFFF), GREEN = TextColor.color(0x78E696), RED = TextColor.color(0xFF6E64), PALE = TextColor.color(0xC8CCD6);

    /** choosing: the owner is making a new PIN, so the numbers are shown. */
    record State(String title, String sub, String strip, String typed, boolean choosing, boolean locked, boolean owner, boolean hasPin) {}

    SafeScreen() { super("/safe.properties", Key.key("stalin", "safe_ui")); }

    Component draw(State s) {
        TextColor lcd = s.locked() ? RED : GREEN;
        begin();
        art("bg", 0, WHITE);
        if (s.locked()) art("lcd_red", 10, WHITE);
        for (int i = 0; i < 4; i++) {
            art("box", 52 + i * 20, lcd);
            if (i >= s.typed().length()) continue;
            if (s.choosing()) text(s.typed().substring(i, i + 1), 56 + i * 20, DIGIT, 1, lcd);
            else art("dot", 55 + i * 20, lcd);
        }
        if (s.choosing()) art("save", 115, WHITE);
        if (s.owner()) {
            if (s.hasPin()) art(s.choosing() ? "cancel" : "newpin", 7, WHITE);
            art("pickup", 97, WHITE);
        }
        middle(s.title(), TITLE, lcd);
        middle(s.sub(), SUB, lcd);
        middle(s.strip(), STRIP, PALE);
        return end();
    }

    private void middle(String s, Key font, TextColor color) { text(s, 88 - width(s, 1) / 2, font, 1, color); }
}
