package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.Locale;
import java.util.Map;

/** The colors of the liquids. The names are a little softer than on a screen, because everything is as thick as cream. */
final class Palette {
    private static final Map<String, String> COLORS = Map.ofEntries(
            Map.entry("white", "#ffffff"), Map.entry("red", "#e74b54"), Map.entry("orange", "#f99530"), Map.entry("yellow", "#ffd44b"),
            Map.entry("green", "#59c07c"), Map.entry("blue", "#458eea"), Map.entry("violet", "#9c65da"), Map.entry("pink", "#f995bc"),
            Map.entry("brown", "#a27045"), Map.entry("grey", "#a2a8b3"), Map.entry("black", "#30343f"));

    private Palette() {
    }

    /**
     * @return for example "#e74b54", or null for white
     * @throws IllegalArgumentException if there is no such color
     */
    static String color(String name) {
        String color = name.strip().toLowerCase(Locale.ROOT).replace("gray", "grey");
        if (color.isEmpty() || color.equals("white")) {
            return null;
        }
        if (color.matches("#[0-9a-f]{6}")) {
            return color;
        }
        if (color.matches("#[0-9a-f]{3}")) {
            return color.replaceAll("([0-9a-f])", "$1$1");
        }
        String known = COLORS.getOrDefault(color, Checker.mostSimilar(color, COLORS.keySet()).map(COLORS::get).orElse(null));
        if (known == null) {
            throw new IllegalArgumentException("There is no color \"" + name + "\". Possible is " + Grammar.COLORS + " or \"#rrggbb\"");
        }
        return known;
    }

    static Integer number(String color) {
        return color == null ? null : Integer.valueOf(color.substring(1), 16);
    }
}
