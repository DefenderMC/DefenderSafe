package smp.defender.common;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;

/** Draws a picture with a chest title, using glyphs from the resource pack placed at exact pixels. */
public abstract class Canvas {
    private final Map<String, int[]> glyphs = new HashMap<>();
    private TextComponent.Builder out;
    private int pen;
    private final Key ui;

    protected Canvas(String table, Key ui) {
        this.ui = ui;
        Properties p = new Properties();
        try (var in = new InputStreamReader(getClass().getResourceAsStream(table), StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (IOException e) { throw new IllegalStateException(e); }
        for (String name : p.stringPropertyNames())
            glyphs.put(name, Arrays.stream(p.getProperty(name).split(",")).mapToInt(Integer::parseInt).toArray());
    }

    protected final void moveTo(int x) {
        int d = x - pen;
        if (d == 0) return;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 9; i++) if ((Math.abs(d) >> i & 1) == 1) s.append((char) ((d < 0 ? 0xE100 : 0xE110) + i));
        out.append(Component.text(s.toString()).font(ui));
        pen = x;
    }

    protected final void art(String name, int x, TextColor color) {
        int[] g = glyphs.get(name);
        moveTo(x);
        out.append(Component.text(String.valueOf((char) g[0]), color).font(ui));
        pen += g[1];
    }

    protected final int width(String s, int scale) {
        int w = 0;
        for (char c : s.toCharArray()) w += glyphs.get("ascii" + scale)[c - 32];
        return w;
    }

    protected final void text(String raw, int x, Key font, int scale, TextColor color) {
        String s = raw.replaceAll("[^ -~]", "?");
        moveTo(x);
        out.append(Component.text(s, color).font(font));
        pen += width(s, scale);
    }

    protected final void begin() {
        out = Component.text();
        pen = 8; // where a chest title starts
    }

    protected final Component end() { return out.build(); }

    /** A solid bar, put together from pieces that are 1, 2, 4... pixels wide. */
    protected final void bar(String name, int x, int length, TextColor color) {
        for (int i = 6; i >= 0; i--) if ((length >> i & 1) == 1) { art(name + i, x, color); x += 1 << i; }
    }

    /** A row of 2x2 dots. Neighbours with the same colour are joined to keep the title small. */
    protected final void dots(String row, int x, int[] colors) {
        String dot = (char) glyphs.get(row)[0] + "\uE100"; // the dot, then one pixel back
        moveTo(x);
        for (int i = 0; i < colors.length; ) {
            int from = i;
            while (i < colors.length && colors[i] == colors[from]) i++;
            out.append(Component.text(dot.repeat(i - from), TextColor.color(colors[from])).font(ui));
        }
        pen += colors.length * 2;
    }
}
