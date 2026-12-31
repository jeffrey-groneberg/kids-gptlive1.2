package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The language in which the director writes scenes. This is the only place that defines it: {@link Checker} checks and
 * corrects every line with it, and {@link Script} explains it to the director with the same words. So both can never
 * disagree.
 *
 * <p>To add something new: describe it here, read it in {@link SceneReader}, and let the page show it.
 */
final class Grammar {
    /** What a field can contain. */
    enum Type {
        /** A number, or a formula with t, s, i, n. */
        FORMULA("N"),
        NUMBER("number"),
        FLAG("true"),
        TEXT("\"text\""),
        /** One text, or a list of texts. */
        TEXTS("\"text\" or [\"..\",\"..\"]"),
        CHOICE(""),
        /** One choice, or a list of several. */
        CHOICES(""),
        /** The name of a thing, a layer or a named part. */
        NAME("name"),
        NAMES("[names]"),
        /** Where something is: [where, name]. */
        PLACE("[where, name]"),
        /** A place, a name, or a point [x, y]. */
        TARGET("name, [where, name] or [x, y]"),
        /** Several of them. */
        TARGETS("[TARGET, TARGET, ...]"),
        /** Three numbers, or one if all are equal. */
        POINT(""),
        FORM("FORM"),
        COLOR("COLOR");

        private final String shown;

        Type(String shown) {
            this.shown = shown;
        }
    }

    record Field(String name, Type type, String meaning, List<String> choices, double least, double most) {
    }

    /** @param example a complete line that also passes the checker */
    record Element(String name, Type nameType, String meaning, Map<String, Field> fields, String example) {
    }

    static final List<String> WHERE = List.of("above", "below", "left of", "right of", "on", "in", "in front of", "behind", "around");
    static final List<String> LAYOUTS = List.of("row", "column", "grid", "circle", "pile", "scattered");
    /** Everything is liquid. There are no real materials. */
    static final List<String> LIQUIDS = List.of("thick", "clear", "glowing");
    static final List<String> VIEWS = List.of("front", "corner", "side", "top", "back");
    static final List<String> CUTS = List.of("quarter", "half", "top");
    static final List<String> BEHAVIORS = List.of("spin", "orbit", "float", "bounce", "jump", "walk", "swim", "swing", "shake", "nod",
            "pulse", "grow", "shrink", "rise", "fall", "roll", "flicker");
    static final List<String> LINKS = List.of("rod", "rope", "muscle");
    static final List<String> MOODS = List.of("happy", "calm", "sad", "angry", "scared", "surprised", "tired", "hurt");
    static final List<String> POSES = List.of("stands", "sits", "walks", "runs", "jumps", "lies", "sleeps", "waves", "points", "reaches",
            "holds", "pushes", "eats", "speaks", "breathes", "cheers", "claps", "covers face", "yawns");
    /** Every form has these points. */
    static final List<String> ENDS = List.of("left end", "right end", "top end", "bottom end");
    static final List<String> PERSONS = List.of("child", "adult", "baby");
    /** Things can hold on to them, see {@code skeleton.ts}. */
    static final List<String> BODY = List.of("head", "eye", "nose", "mouth", "ear", "belly", "arm", "hand", "other hand", "leg", "foot");
    static final List<String> COLORS = List.of("white", "red", "orange", "yellow", "green", "blue", "violet", "pink", "brown", "grey", "black");

    private static final Map<String, Element> ELEMENTS = new LinkedHashMap<>();

    private Grammar() {
    }

    static {
        element("idea", Type.TEXT, "Your plan, always the first line: what can be seen and what it makes clear.",
                "{\"idea\":\"The moon circles around the earth, and always the same side looks at us.\"}");
        element("thing", Type.NAME, "Something with a body. Its name is unique. If the same name comes once more with a later "
                        + "time, the thing changes: a caterpillar becomes a butterfly, a balloon becomes red, a letter goes to another house. Write only what is "
                        + "different then, everything else stays as it was. The same name in the next scene is still the same thing.",
                "{\"thing\":\"moon\",\"form\":\"moon\",\"size\":0.14,\"does\":\"orbit\",\"around\":\"earth\",\"label\":\"moon\"}",
                field("form", Type.FORM, "see below"),
                field("at", Type.PLACE, "where it is, seen from another thing. The page finds the exact place and keeps it there, also when the "
                        + "other thing moves. where is " + quoted(WHERE) + ", or a point of the other thing, such as \"mouth\". Everything has the points \"left end\" \"right end\" \"top end\" \"bottom end\". \"in\" is its "
                        + "middle, also for what can be seen inside of something open. \"on\" stands on top of it. \"in front of\" stands before it on the "
                        + "same ground, like a child in front of a house"),
                choice("layout", LAYOUTS, "how copies are arranged. The page calculates the distances, so nobody has to count wrong"),
                number("copies", 1, 120, "how many"),
                flag("each", "with at: so many copies for EACH copy of the other thing, for example 4 strawberries on each plate. The page makes room for them, "
                        + "also if every child gets several different things at the same place"),
                formula("size", "half of its longer side: 0.06 tiny, 0.2 medium, 0.5 large, 0.85 fills the stage"),
                number("real", 0, 1e15, "INSTEAD of size when true proportions matter: the length of its longer side in reality. Use the same unit "
                        + "for all things of the scene, and the page draws them to scale"),
                formula("x", "place, or with at how far it is moved from there"),
                formula("y", "the same"),
                formula("turn", "degrees, counterclockwise"),
                field("pivot", Type.TEXT, "the point of the thing that stays exactly at its place, and around which it turns, for example \"left end\". "
                        + "For everything with a joint or a hinge: an arm, a door, a lever, a wiper, a jaw, a pendulum, the hand of a clock. The forearm has its \"left end\" at the \"right end\" of the upper arm"),
                field("color", Type.COLOR, "without it a thing is white"),
                choice("liquid", LIQUIDS, "thick as cream is normal, clear as water, glowing as lava or sunlight"),
                flag("shines", "it is a lamp: it lights up the other things, and their far side becomes dark, as with day and night"),
                choices("does", BEHAVIORS, "how it moves by itself, several are possible. spin turns it like a wheel"),
                field("around", Type.NAME, "the middle of an orbit"),
                number("speed", 0.05, 10, "1 is normal"),
                choice("view", VIEWS, "from where it is seen, only for simple forms and forms made of parts. corner shows most of them. Finished sculptures are always seen as described"),
                choice("open", CUTS, "cuts it open, so that its layers can be seen"),
                field("via", Type.TARGETS, "when it goes from its last place to this one: the points in between, for example around a corner"),
                number("takes", 0, 20, "seconds that this change or way takes. Without it 1"),
                formula("fill", "makes it a clear vessel with liquid in it: 0 is empty, 1 is full. For glasses, tanks, stomachs, lungs, batteries, months"),
                field("filled", Type.COLOR, "color of this liquid"),
                field("lens", Type.NAME, "it is seen inside of this lens. Its x and y are then places in the lens from -1 to 1"),
                flag("melt", "it flows together with what it touches, like water. Without it things are solid, later lines lie in front"),
                field("label", Type.TEXT, "1 to 3 words beside it"));
        element("layer", Type.NAME, "One layer inside of a thing with \"open\", from the outside to the middle, one line each. Layers follow "
                        + "the outside like the skin and the flesh of an apple: earth, tooth, tree trunk, planet. What lies somewhere else inside, for example an "
                        + "organ or a chamber of magma, is no layer but a named part or a thing of its own in front.",
                "{\"layer\":\"mantle\",\"in\":\"earth\",\"thickness\":2900,\"color\":\"orange\",\"liquid\":\"glowing\",\"when\":\"mantle\"}",
                field("in", Type.NAME, "the thing"),
                number("thickness", 0, 1e15, "in the same unit as real, or as a part of the way to the middle from 0 to 1"),
                field("color", Type.COLOR, ""),
                choice("liquid", LIQUIDS, ""));
        element("group", Type.NAME, "Things that belong together. What happens to the group happens to all of them.",
                "{\"group\":\"car\",\"of\":[\"body\",\"wheels\"],\"x\":\"go(-0.8,0.8,0,5)\"}",
                field("of", Type.NAMES, "names of things"),
                formula("x", "moves all"), formula("y", "moves all"), formula("turn", "turns all around their middle"),
                formula("size", "1 is as written, 2 is twice as large"),
                choice("layout", LAYOUTS, "arranges the things side by side without calculating"),
                choices("does", BEHAVIORS, ""), number("speed", 0.05, 10, ""));
        element("stream", Type.NAME, "Many small things on their way: rain, steam, smoke, light, electricity, blood, a swarm.",
                "{\"stream\":\"steam\",\"from\":\"sea\",\"to\":\"cloud\",\"form\":\"drop\",\"size\":0.03,\"amount\":14,\"width\":0.3}",
                field("lens", Type.NAME, "it happens inside of this lens, so [x,y] are places in the lens from -1 to 1"),
                field("from", Type.TARGET, "where they start"),
                field("to", Type.TARGET, "where they arrive"),
                field("via", Type.TARGETS, "points in between, in their order: around a corner, through a pipe, or a wall from which something bounces back"),
                flag("pipe", "a clear tube around the way: a blood vessel, a water pipe, a cable, a throat"),
                number("pours", 0, 1, "\"from\" really becomes less and \"to\" becomes more. The number is the part of \"to\" that it fills: 1 all of it, "
                        + "0.25 a quarter. With \"fill\" the levels sink and rise, other things shrink and grow"),
                field("form", Type.FORM, "normally ball or drop"),
                field("label", Type.TEXT, "1 to 3 words beside its way"),
                number("size", 0.01, 0.2, ""),
                number("amount", 1, 40, "how many are on their way at the same time"),
                number("width", 0, 2, "how far apart they are, 0 is a single line"),
                number("speed", 0.05, 10, "1 is normal"),
                field("color", Type.COLOR, ""),
                choice("liquid", LIQUIDS, ""));
        element("link", Type.NAME, "A body that holds on to both of its ends, wherever they move: a rod between a wheel and a piston, a rope, a muscle "
                        + "between two bones that gets thick when it gets short, an arm that holds something.",
                "{\"link\":\"rod\",\"from\":\"crank\",\"to\":\"piston\",\"type\":\"rod\",\"size\":0.04}",
                field("lens", Type.NAME, "it happens inside of this lens, so [x,y] are places in the lens from -1 to 1"),
                field("from", Type.TARGET, "one end. A named part moves with its thing"),
                field("to", Type.TARGET, "the other end"),
                choice("type", LINKS, "rod is straight and stiff, rope hangs a little, muscle bulges when it is short"),
                number("size", 0.01, 0.2, "half of its thickness"),
                field("color", Type.COLOR, ""),
                choice("liquid", LIQUIDS, ""),
                field("label", Type.TEXT, "1 to 3 words"));
        element("lens", Type.NAME, "A round window in which something is much larger: what is too small to see, what happens inside, or the same place "
                        + "before and after. Put things into it with their field \"lens\"; The best way to show WHY "
                        + "something happens.",
                "{\"lens\":\"close-up\",\"of\":\"skin\",\"size\":0.45,\"label\":\"a thousand times bigger\"}",
                field("of", Type.TARGET, "the place that is magnified. A line leads there. Without it, it is simply a second picture"),
                field("at", Type.PLACE, "as for things"),
                formula("x", ""), formula("y", ""), formula("size", "0.35 to 0.6"),
                field("label", Type.TEXT, "1 to 3 words"));
        element("label", Type.TEXT, "Words beside the stage with a line to exactly the point they mean. The best way to name parts and layers. "
                        + "The page finds free places.",
                "{\"label\":\"Outer core: liquid\",\"of\":\"outer core\",\"when\":[\"liquid\",\"core\"]}",
                field("of", Type.TARGET, "what it names"),
                field("color", Type.COLOR, ""));
        element("arrow", Type.TARGET, "From one thing to another.",
                "{\"arrow\":\"sun\",\"to\":\"sea\",\"label\":\"warmth\",\"flow\":true}",
                field("lens", Type.NAME, "it happens inside of this lens, so [x,y] are places in the lens from -1 to 1"),
                field("to", Type.TARGET, "where it ends"),
                field("via", Type.TARGETS, "points in between"),
                field("label", Type.TEXT, "1 to 3 words"),
                flag("flow", "drops move along it"),
                field("color", Type.COLOR, ""));
        element("text", Type.TEXTS, "Large words or numbers. A list of texts is arranged like copies, for example a number on every box.",
                "{\"text\":\"3 + 2 = 5\",\"at\":[\"below\",\"balls\"],\"size\":0.2}",
                field("at", Type.PLACE, "\"on\" a sign or a page writes on it"),
                choice("layout", LAYOUTS, ""),
                formula("x", ""), formula("y", ""), formula("size", "height of the letters, 0.13 to 0.25"),
                field("color", Type.COLOR, ""));
        element("list", Type.TEXTS, "Facts to read: names, steps, a forecast. It covers everything below y = 0.35. Two lists stand side by side.",
                "{\"list\":[\"flour\",\"eggs\",\"milk\"],\"title\":\"Ingredients\"}",
                field("title", Type.TEXT, ""),
                flag("numbered", "only if the order matters"));
        element("camera", Type.TARGET, "Comes closer to something, or back to \"all\".",
                "{\"camera\":\"Kern\",\"zoom\":2.5,\"when\":\"innen\"}",
                number("zoom", 1, 6, "how much closer"));
        element("length", Type.NUMBER, "Always the last line: the scene begins again after so many seconds. Leave it out if the last picture should "
                + "stay or if words are awaited with when.", "{\"length\":12}");
        element("keep", Type.FLAG, "What is visible or already coming stays.", "{\"keep\":true}");
        element("none", Type.FLAG, "Nothing has to be seen.", "{\"none\":true}");
        // These three belong to everything that can appear.
        for (Element element : ELEMENTS.values()) {
            if (List.of("thing", "layer", "group", "stream", "link", "lens", "label", "arrow", "text", "list", "camera").contains(element.name())) {
                put(element, field("when", Type.TEXTS, ""));
                put(element, field("once", Type.NAMES, ""));
                put(element, number("after", 0, 60, ""));
                put(element, number("until", 0, 60, ""));
            }
        }
    }

    /** One simple part of a form that is built from parts. */
    static final Element PART = new Element("part", Type.CHOICE, "", new LinkedHashMap<>(), "");

    static {
        PART.fields().put("form", choice("form", List.of("ball", "box", "cylinder", "limb", "ring", "cone"),
                "limb is a rounded stick from \"at\" to \"to\", a cone stands on its flat base at \"at\" and ends at \"to\", a cylinder stands upright, a ring faces the viewer"));
        PART.fields().put("at", field("at", Type.POINT, "[x,y,z] its middle. x to the right, y up, z to the viewer, all from -1 to 1"));
        PART.fields().put("to", field("to", Type.POINT, "[x,y,z] the end of a limb or a cone"));
        PART.fields().put("size", field("size", Type.POINT, "ball and box: [half width, half height, half depth]. limb and cone: [radius at the start, "
                + "radius at the end]. cylinder: [radius, half height]. ring: [radius, thickness]. One number if all are equal"));
        PART.fields().put("turn", number("turn", -360, 360, "degrees, counterclockwise"));
        PART.fields().put("color", field("color", Type.COLOR, ""));
        PART.fields().put("liquid", choice("liquid", LIQUIDS, ""));
        PART.fields().put("name", field("name", Type.TEXT, "so that labels and arrows can point at it"));
        PART.fields().put("mirror", flag("mirror", "the same part once more on the other side, for example the second eye"));
        PART.fields().put("repeat", number("repeat", 2, 24, "so many times in a circle around the middle, for example petals or spokes"));
        PART.fields().put("cut", flag("cut", "takes away instead of adding: a hole, an open mouth"));
    }

    /** The form of parts as text, for the director. */
    static String partExplained() {
        return PART.fields().values().stream().map(Grammar::explained).collect(Collectors.joining());
    }

    static Map<String, Element> elements() {
        return ELEMENTS;
    }

    /** The whole language as text, for the director. */
    static String explained() {
        return ELEMENTS.values().stream().filter(element -> !List.of("keep", "none", "idea").contains(element.name()))
                .map(Grammar::explained).collect(Collectors.joining("\n"));
    }

    private static String explained(Element element) {
        StringBuilder text = new StringBuilder(element.name().toUpperCase()).append(": ").append(element.meaning())
                .append("\n  for example ").append(element.example());
        element.fields().values().forEach(field -> text.append(explained(field)));
        return text.toString();
    }

    private static String explained(Field field) {
        return "\n  " + field.name() + ": " + (field.choices().isEmpty() ? field.type().shown : quoted(field.choices()))
                + (field.meaning().isEmpty() ? "" : " - " + field.meaning());
    }

    private static String quoted(List<String> choices) {
        return choices.stream().map(choice -> "\"" + choice + "\"").collect(Collectors.joining(" "));
    }

    private static void element(String name, Type nameType, String meaning, String example, Field... fields) {
        Map<String, Field> byName = new LinkedHashMap<>();
        for (Field field : fields) {
            byName.put(field.name(), field);
        }
        ELEMENTS.put(name, new Element(name, nameType, meaning, byName, example));
    }

    private static void put(Element element, Field field) {
        element.fields().putIfAbsent(field.name(), field);
    }

    private static Field field(String name, Type type, String meaning) {
        return new Field(name, type, meaning, List.of(), 0, 0);
    }

    private static Field formula(String name, String meaning) {
        return new Field(name, Type.FORMULA, meaning, List.of(), 0, 0);
    }

    private static Field number(String name, double least, double most, String meaning) {
        return new Field(name, Type.NUMBER, meaning, List.of(), least, most);
    }

    private static Field flag(String name, String meaning) {
        return new Field(name, Type.FLAG, meaning, List.of(), 0, 0);
    }

    private static Field choice(String name, List<String> choices, String meaning) {
        return new Field(name, Type.CHOICE, meaning, new ArrayList<>(choices), 0, 0);
    }

    private static Field choices(String name, List<String> choices, String meaning) {
        return new Field(name, Type.CHOICES, meaning, new ArrayList<>(choices), 0, 0);
    }
}
