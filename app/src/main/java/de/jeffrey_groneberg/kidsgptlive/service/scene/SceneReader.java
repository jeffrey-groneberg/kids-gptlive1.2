package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Behavior;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Motion;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Paint;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Place;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Spot;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement.Timing;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Cut;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Look;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Part;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.Point;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec.View;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService.Form;
import de.jeffrey_groneberg.kidsgptlive.service.shape.Formula;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reads the lines that the scene model writes and prepares their forms. The {@link Checker} has already corrected single
 * fields. This class knows the whole scene: which things there are, and what belongs to what.
 */
final class SceneReader {
    static final int MOST_THINGS = 20;
    /** All copies of all things together. A weak display cannot draw more. */
    static final int MOST_BODIES = 160;
    /** A month has 31 days. */
    private static final int MOST_TEXTS = 31;
    private static final int MOST_ITEMS = 12;
    private static final int MOST_PARTS = 40;
    private static final int LONGEST_LABEL = 40;
    private static final int LONGEST_TEXT = 70;
    private static final double LONGEST_TIME = 60;
    /** What is thinner than this cannot be seen. */
    private static final double THINNEST_LAYER = 0.04;
    private static final String[] VARIABLES = {"t", "s", "i", "n"};

    private static final String NEVER_OPEN = "A person is never cut open. Take a lens of one of its points, or \"liquid\":\"clear\" and put things at its points";
    /** The page draws persons itself. */
    private static final Form PERSON = new Form("", Grammar.BODY.stream().map(name -> new Spot(name, 0, null, 0, 0)).toList());

    /** Turns a form into the address where the display gets it. */
    interface Forms {
        Form prepare(ShapeSpec form);

        /** The names of all finished sculptures. */
        Collection<String> names();
    }

    /** A form for which the image model is needed. */
    record Sculpture(String name, String look) {
    }

    /** What was written about a thing that can be cut open. */
    private static final class Openable {
        private final ShapeSpec outside;
        private final Cut cut;
        private final Double real;
        private final List<JsonNode> layers = new ArrayList<>();
        /** It has to be cut open, also if nothing is said about its inside. */
        private boolean waits;

        private Openable(ShapeSpec outside, Cut cut, Double real) {
            this.outside = outside;
            this.cut = cut;
            this.real = real;
        }
    }

    private final Forms forms;
    private final Checker checker = new Checker();
    /** Every thing as it was written last, with everything that has stayed the same. */
    private final Map<String, ObjectNode> last = new HashMap<>();
    private final Map<String, Openable> openable = new LinkedHashMap<>();
    /** Everything that has a name, with its number of copies. */
    private final Map<String, Integer> known = new HashMap<>();
    private final Map<String, List<Spot>> spots = new HashMap<>();
    /** Names that were used, and in which line. */
    private final Map<String, String> used = new LinkedHashMap<>();
    private final List<String> notes = new ArrayList<>();
    private Sculpture sculpture;
    private int things;
    private int bodies;

    SceneReader(Forms forms) {
        this.forms = forms;
    }

    /**
     * @return usually one element. None for a layer, because a thing is only cut open when all of its layers are known.
     * @throws IllegalArgumentException with a reason, when the line makes no sense
     */
    List<SceneElement> read(JsonNode written) {
        JsonNode line = checker.check(written);
        List<SceneElement> result = new ArrayList<>();
        if (line.has("layer") && line.path("layer").isString()) {
            layer(line);
            return result;
        }
        result.addAll(opened());
        result.add(element(line, written.toString()));
        return result;
    }

    /** No more lines will come. */
    List<SceneElement> finish() {
        return opened();
    }

    /** The image model has to make this one, if the last line asked for it. */
    Optional<Sculpture> takeSculpture() {
        Sculpture result = sculpture;
        sculpture = null;
        return Optional.ofNullable(result);
    }

    /** What was corrected since the last question. */
    List<String> takeNotes() {
        List<String> result = new ArrayList<>(checker.takeNotes());
        result.addAll(notes);
        notes.clear();
        return result;
    }

    /** Lines that speak of something that does not exist, with the reason. */
    Map<String, String> withoutTarget() {
        Map<String, String> result = new LinkedHashMap<>();
        used.forEach((name, line) -> {
            if (!known.containsKey(name)) {
                result.put(line, "There is no thing, layer or named part \"" + name + "\". There is " + known.keySet());
            }
        });
        return result;
    }

    private SceneElement element(JsonNode line, String written) {
        if (line.has("thing")) {
            return thing(line, written);
        }
        if (line.has("group")) {
            String name = line.path("group").asString();
            List<String> members = strings(line.path("of")).stream().map(member -> name(member, written)).toList();
            if (members.isEmpty()) {
                throw new IllegalArgumentException("A group needs \"of\" with the names of its things");
            }
            known.put(key(name), 1);
            return new SceneElement.Group(name, members, motion(line, "x", 0.0), motion(line, "y", 0.0), motion(line, "turn", 0.0),
                    motion(line, "size", 1.0), textOrNull(line, "layout"), behavior(line, written), timing(line, written));
        }
        if (line.has("stream")) {
            String name = line.path("stream").asString();
            if (!line.has("from") || !line.has("to")) {
                throw new IllegalArgumentException("A stream needs \"from\" and \"to\"");
            }
            known.put(key(name), 1);
            Form form = forms.prepare(spec(line.path("form"), View.FRONT));
            boolean pipe = line.path("pipe").asBoolean(false);
            return new SceneElement.Stream(name, target(line.path("from"), written), target(line.path("to"), written), via(line, written),
                    form.address(), line.path("size").asDouble(0.035), line.path("amount").asInt(12), line.path("width").asDouble(pipe ? 0 : 0.15),
                    line.path("speed").asDouble(1), pipe, line.path("pours").asDouble(0), paint(line), words(line.path("label"), LONGEST_LABEL), lens(line, written), timing(line, written));
        }
        if (line.has("link")) {
            String name = line.path("link").asString();
            if (!line.has("from") || !line.has("to")) {
                throw new IllegalArgumentException("A link needs \"from\" and \"to\"");
            }
            known.put(key(name), 1);
            return new SceneElement.Link(name, target(line.path("from"), written), target(line.path("to"), written), line.path("type").asString("rod"),
                    line.path("size").asDouble(0.04), paint(line), words(line.path("label"), LONGEST_LABEL), lens(line, written), timing(line, written));
        }
        if (line.has("lens") && !line.has("arrow")) {
            String name = line.path("lens").asString();
            known.put(key(name), 1);
            return new SceneElement.Lens(name, line.has("of") ? target(line.path("of"), written) : null, place(line, written), motion(line, "x", null),
                    motion(line, "y", null), motion(line, "size", 0.45), words(line.path("label"), LONGEST_LABEL), timing(line, written));
        }
        // "label" is also a field, so it comes after everything that can have one.
        if (line.has("arrow")) {
            if (!line.has("to")) {
                throw new IllegalArgumentException("An arrow needs \"to\"");
            }
            return new SceneElement.Arrow(target(line.path("arrow"), written), target(line.path("to"), written), via(line, written),
                    words(line.path("label"), LONGEST_LABEL), line.path("flow").asBoolean(false), color(line), lens(line, written), timing(line, written));
        }
        if (line.has("label")) {
            if (!line.has("of")) {
                throw new IllegalArgumentException("A label needs \"of\", the name of what it means");
            }
            return new SceneElement.Label(words(line.path("label"), LONGEST_LABEL), target(line.path("of"), written), color(line), timing(line, written));
        }
        if (line.has("list")) {
            return new SceneElement.Items(words(line.path("title"), LONGEST_LABEL), strings(line.path("list")).stream().limit(MOST_ITEMS)
                    .map(item -> shortened(item, LONGEST_TEXT)).toList(), line.path("numbered").asBoolean(false), timing(line, written));
        }
        if (line.has("text")) {
            List<String> texts = strings(line.path("text")).stream().map(text -> shortened(text, LONGEST_TEXT)).toList();
            if (texts.size() > MOST_TEXTS) {
                throw new IllegalArgumentException("Nobody can read more than " + MOST_TEXTS + " texts");
            }
            return new SceneElement.Text(texts, place(line, written), textOrNull(line, "layout"), motion(line, "x", null), motion(line, "y", null),
                    motion(line, "size", 0.16), color(line), timing(line, written));
        }
        if (line.has("camera")) {
            JsonNode of = line.path("camera");
            return new SceneElement.Camera(of.asString("").equalsIgnoreCase("all") ? null : target(of, written),
                    line.path("zoom").asDouble(2), timing(line, written));
        }
        if (line.has("length")) {
            return new SceneElement.Length(Math.clamp(line.path("length").asDouble(12), 3, LONGEST_TIME));
        }
        throw new IllegalArgumentException("Unknown element");
    }

    /**
     * Whoever writes a thing for the second time only writes what is different. With a new form it is described from the beginning, but it
     * is still of the same liquid and stays where it was.
     */
    private JsonNode completed(JsonNode line) {
        String name = key(line.path("thing").asString());
        ObjectNode result = line.deepCopy().asObject();
        ObjectNode before = last.get(name);
        if (before != null) {
            boolean moves = line.has("at") || line.has("x") || line.has("y");
            // "x" alone means that "y" stays the same.
            boolean isNear = line.has("at") || before.has("at");
            before.properties().forEach(old -> {
                String field = old.getKey();
                boolean stays = switch (field) {
                    case "at", "each" -> !moves;
                    case "x", "y" -> !moves || !isNear;
                    case "size", "real" -> !line.has("size") && !line.has("real");
                    case "lens", "color", "liquid" -> true;
                    case "copies", "layout", "form", "view", "fill", "filled", "melt", "shines", "pivot", "turn" -> !line.has("form");
                    case "does", "around", "speed" -> !line.has("form") && !moves && !line.has("does");
                    case "label" -> !line.has("form") && !moves;
                    default -> false;
                };
                if (stays && !line.has(field)) {
                    result.set(field, old.getValue());
                }
            });
        }
        last.put(name, result);
        return result;
    }

    /** The joint around which it turns. */
    private String pivot(JsonNode line, Form form) {
        String wanted = line.path("pivot").asString("").strip();
        if (wanted.isEmpty() || List.of("in", "middle", "center").contains(key(wanted))) {
            return null;
        }
        List<String> possible = Stream.concat(Grammar.ENDS.stream(), form.spots().stream().map(Spot::name).filter(name -> !name.isBlank())).toList();
        return possible.stream().filter(point -> key(point).equals(key(wanted))).findFirst().or(() -> possible.stream().filter(point -> point.equals(key(wanted) + " end")).findFirst())
                .or(() -> Checker.mostSimilar(wanted, possible)).orElseGet(() -> {
            notes.add("\"pivot\" cannot be \"" + wanted + "\". Possible is " + possible);
            return null;
        });
    }

    private SceneElement thing(JsonNode difference, String written) {
        JsonNode line = completed(difference);
        String name = line.path("thing").asString();
        if (!line.has("form")) {
            last.remove(key(name));
            if (known.containsKey(key(name)) && line.has("label")) {
                // It is a part of something else, and only its name is meant.
                return new SceneElement.Label(words(line.path("label"), LONGEST_LABEL), new Place(null, name, 0, 0), color(line), timing(line, written));
            }
            throw new IllegalArgumentException(known.containsKey(key(name)) ? "\"" + name + "\" is a part of another thing and cannot change alone. Write the whole thing again"
                    : "A new thing needs a \"form\"");
        }
        Place at = place(line, written);
        boolean each = line.path("each").asBoolean(false) && at != null;
        int copies = Math.max(1, line.path("copies").asInt(1));
        int all = copies * (each ? known.getOrDefault(key(at.of()), 1) : 1);
        // Never only a part of them: a wrong number would be worse than no picture.
        if (things >= MOST_THINGS || bodies + all > MOST_BODIES) {
            throw new IllegalArgumentException("There are already too many things. At most " + MOST_BODIES + " bodies are possible");
        }
        View view = view(line.path("view").asString("front"));
        SceneElement.Figure figure = line.path("form").has("figure") ? figure(line.path("form"), written) : null;
        ShapeSpec spec = figure == null ? spec(line.path("form"), view) : null;
        boolean rough = sculpture != null;
        Form form = figure == null ? forms.prepare(spec) : PERSON;
        Double real = line.has("real") ? line.path("real").asDouble() : null;
        things++;
        bodies += all;
        known.put(key(name), all);
        spots.put(key(name), form.spots());
        form.spots().stream().filter(spot -> !spot.name().isBlank()).forEach(spot -> known.putIfAbsent(key(spot.name()), 1));
        if (figure != null) {
            if (line.has("open")) {
                notes.add(NEVER_OPEN);
            }
        } else if (line.has("open") || !openable.containsKey(key(name))) {
            Cut cut = Cut.valueOf(line.path("open").asString("quarter").toUpperCase(Locale.ROOT));
            openable.put(key(name), new Openable(spec, cut, real));
            openable.get(key(name)).waits = line.has("open");
        }
        return new SceneElement.Thing(name, form.address(), form.spots(), at, motion(line, "x", null), motion(line, "y", null),
                line.has("size") || real == null ? motion(line, "size", 0.3) : null, real, motion(line, "turn", 0.0), paint(line), copies,
                textOrNull(line, "layout"), each,
                behavior(line, written), line.path("shines").asBoolean(false), words(line.path("label"), LONGEST_LABEL), timing(line, written),
                line.path("melt").asBoolean(false), rough, new SceneElement.Way(via(line, written), line.path("takes").asDouble(1)),
                line.has("fill") ? new SceneElement.Filling(motion(line, "fill", 0.0), line.has("filled") ? Palette.color(line.path("filled").asString()) : null) : null,
                lens(line, written), pivot(line, form), figure);
    }

    private String lens(JsonNode line, String written) {
        return line.has("lens") ? name(line.path("lens").asString(), written) : null;
    }

    private List<Place> via(JsonNode line, String written) {
        return line.path("via").valueStream().map(point -> target(point, written)).toList();
    }

    private void layer(JsonNode line) {
        String thing = key(line.path("in").asString(""));
        Openable openable = this.openable.get(thing);
        if (openable == null) {
            throw new IllegalArgumentException(known.containsKey(thing) ? NEVER_OPEN
                    : "\"in\" has to be the name of a thing that is already there: " + this.openable.keySet());
        }
        known.put(key(line.path("layer").asString()), 1);
        openable.layers.add(line);
    }

    /** All things whose layers are complete now. */
    private List<SceneElement> opened() {
        List<SceneElement> result = new ArrayList<>();
        openable.forEach((name, thing) -> {
            if (thing.layers.isEmpty() && !thing.waits) {
                return;
            }
            thing.waits = false;
            List<ShapeSpec.Layer> layers = layers(thing);
            Form form = forms.prepare(new ShapeSpec.Opened(thing.outside, thing.cut, layers));
            result.add(new SceneElement.Opened(name, form.address(), form.spots(), thing.layers.stream()
                    .map(line -> new SceneElement.Layer(line.path("layer").asString(), timing(line, line.toString()))).toList()));
            thing.layers.clear();
        });
        return result;
    }

    /** Thicknesses in kilometres, or as a part of the way, or not at all: together they always reach the middle. */
    private static List<ShapeSpec.Layer> layers(Openable thing) {
        double given = thing.layers.stream().mapToDouble(line -> line.path("thickness").asDouble(0)).sum();
        long missing = thing.layers.stream().filter(line -> line.path("thickness").asDouble(0) <= 0).count();
        double whole = given > 1.001 && thing.real != null && thing.real / 2 > given ? thing.real / 2 : Math.max(given, given > 1.001 ? given : 1);
        double rest = missing == 0 ? 0 : Math.max(0.1 * whole, whole - given) / missing;
        List<ShapeSpec.Layer> result = new ArrayList<>();
        for (JsonNode line : thing.layers) {
            double thickness = line.path("thickness").asDouble(0) > 0 ? line.path("thickness").asDouble() : rest;
            result.add(new ShapeSpec.Layer(new Look(line.path("layer").asString(), Palette.number(color(line)), textOrNull(line, "liquid")),
                    Math.max(THINNEST_LAYER, thickness / whole)));
        }
        return result;
    }

    /** The words of an element that people can read. They have to be checked before they are shown. */
    static String wordsOf(SceneElement element) {
        return switch (element) {
            case SceneElement.Thing thing -> thing.label() == null ? "" : thing.label();
            case SceneElement.Arrow arrow -> arrow.label() == null ? "" : arrow.label();
            case SceneElement.Label label -> label.text();
            case SceneElement.Text text -> String.join(", ", text.texts());
            case SceneElement.Items items -> (items.title() == null ? "" : items.title() + ": ") + String.join(", ", items.items());
            case SceneElement.Opened opened -> "";
            case SceneElement.Group group -> "";
            case SceneElement.Stream stream -> "";
            case SceneElement.Link link -> link.label() == null ? "" : link.label();
            case SceneElement.Lens lens -> lens.label() == null ? "" : lens.label();
            case SceneElement.Camera camera -> "";
            case SceneElement.Length length -> "";
        };
    }

    // ---- Places and names

    /** Names are compared without capital letters. */
    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    private String name(String name, String written) {
        used.putIfAbsent(key(name), written);
        return name;
    }

    private Place place(JsonNode line, String written) {
        return line.has("at") ? target(line.path("at"), written) : null;
    }

    private Place target(JsonNode value, String written) {
        if (value.isString()) {
            return new Place(null, name(value.asString(), written), 0, 0);
        }
        if (value.path(0).isNumber()) {
            return new Place(null, null, value.path(0).asDouble(), value.path(1).asDouble());
        }
        String where = value.path(0).asString();
        String of = name(value.path(1).asString(), written);
        if (Grammar.WHERE.contains(where)) {
            return new Place(where, of, 0, 0);
        }
        if (Grammar.ENDS.contains(where)) {
            return new Place(where, of, 0, 0);
        }
        List<String> points = spots.getOrDefault(key(of), List.of()).stream().map(Spot::name).toList();
        String meant = points.stream().filter(point -> key(point).equals(where)).findFirst()
                .or(() -> Checker.mostSimilar(where, points)).orElse(null);
        if (meant == null) {
            // Everything has a middle, so the line can still be shown.
            notes.add("\"" + of + "\" has no point \"" + where + "\"" + (points.isEmpty() ? "" : ", only " + points));
            return new Place("in", of, 0, 0);
        }
        return new Place(meant, of, 0, 0);
    }

    // ---- Forms

    private ShapeSpec spec(JsonNode form, View view) {
        if (form.has("figure")) {
            throw new IllegalArgumentException("Only a thing can be a person");
        }
        if (form.isObject()) {
            return described(form, view);
        }
        String name = form.asString("ball").strip();
        if (name.startsWith("text:")) {
            return new ShapeSpec.Text(name.substring(5));
        }
        name = name.toLowerCase(Locale.ROOT).replace(' ', '-').replace('_', '-');
        if (forms.names().contains(name)) {
            return new ShapeSpec.Known(name);
        }
        ShapeSpec simple = simple(name, view);
        if (simple != null) {
            return simple;
        }
        Optional<String> meant = Checker.mostSimilar(name, forms.names());
        if (meant.isPresent()) {
            notes.add("form \"" + name + "\" was read as \"" + meant.get() + "\"");
            return new ShapeSpec.Known(meant.get());
        }
        notes.add("There is no finished sculpture \"" + name + "\", so an artist has to make it. Similar are " + Checker.similar(name, forms.names(), 4));
        sculpture = new Sculpture(name, name.replace('-', ' '));
        return simple("ball", view);
    }

    private ShapeSpec described(JsonNode form, View view) {
        double range = form.path("range").asDouble(1);
        if (form.has("curve")) {
            return new ShapeSpec.Function(ShapeSpec.Function.Form.GRAPH, form.path("curve").asString(), range);
        }
        if (form.has("polar")) {
            return new ShapeSpec.Function(ShapeSpec.Function.Form.POLAR, form.path("polar").asString(), range);
        }
        if (form.has("area")) {
            return new ShapeSpec.Function(ShapeSpec.Function.Form.AREA, form.path("area").asString(), range);
        }
        List<Part> parts = new ArrayList<>();
        for (JsonNode part : form.path("parts")) {
            for (Part one : repeated(checker.check(part, Grammar.PART))) {
                if (parts.size() < MOST_PARTS) {
                    parts.add(one);
                }
            }
        }
        String wanted = form.path("sculpture").asString("").strip();
        if (!wanted.isEmpty()) {
            sculpture = new Sculpture(wanted, form.path("look").asString(wanted).strip());
        }
        if (parts.isEmpty() && wanted.isEmpty()) {
            throw new IllegalArgumentException("A form needs one of \"parts\", \"curve\", \"polar\", \"area\" or \"sculpture\"");
        }
        return parts.isEmpty() ? simple("ball", view) : new ShapeSpec.Model(parts, form.path("soft").asDouble(0.06), view);
    }

    private SceneElement.Figure figure(JsonNode form, String written) {
        String looks = form.path("looks").asString("right").strip();
        return new SceneElement.Figure(oneOf(form, "figure", Grammar.PERSONS), oneOf(form, "mood", Grammar.MOODS), oneOf(form, "pose", Grammar.POSES),
                List.of("left", "right", "front", "nowhere").contains(looks.toLowerCase(Locale.ROOT)) ? looks.toLowerCase(Locale.ROOT) : name(looks, written),
                form.has("wears") ? Objects.requireNonNullElse(Palette.color(form.path("wears").asString()), "#f4f6fb") : null);
    }

    /** The first one is what is meant when nothing is said or something unknown. */
    private String oneOf(JsonNode form, String field, List<String> choices) {
        String wanted = form.path(field).asString(choices.getFirst()).strip().toLowerCase(Locale.ROOT).replace('-', ' ').replace('_', ' ');
        if (choices.contains(wanted)) {
            return wanted;
        }
        String meant = Checker.mostSimilar(wanted, choices).orElse(choices.getFirst());
        notes.add("\"" + field + "\" cannot be \"" + wanted + "\", it was read as \"" + meant + "\". Possible is " + choices);
        return meant;
    }

    private static View view(String name) {
        return switch (name) {
            case "corner" -> new View(35, 24);
            case "side" -> new View(90, 0);
            case "top" -> new View(0, 78);
            case "back" -> new View(180, 0);
            default -> View.FRONT;
        };
    }

    private static ShapeSpec simple(String name, View view) {
        Part part = switch (name) {
            case "ball" -> part(Part.Form.BALL, 1, 1, 1);
            case "box" -> part(Part.Form.BOX, 1, 1, 1);
            case "cylinder" -> part(Part.Form.CYLINDER, 0.6, 1, 0);
            case "disc" -> part(Part.Form.CYLINDER, 1, 0.13, 0);
            case "bar" -> part(Part.Form.BOX, 1, 0.12, 0.3);
            case "ring" -> part(Part.Form.RING, 0.86, 0.12, 0);
            case "cone" -> new Part(Part.Form.CONE, new Point(0, -0.85, 0), new Point(0, 0.9, 0), new Point(0.75, 0.03, 0), 0, false);
            case "drop" -> new Part(Part.Form.LIMB, new Point(0, -0.3, 0), new Point(0, 0.85, 0), new Point(0.62, 0.05, 0), 0, false);
            default -> null;
        };
        // From the front, a disc would only be a line.
        return part == null ? null : new ShapeSpec.Model(List.of(part), 0.02, name.equals("disc") && view.equals(View.FRONT) ? view("corner") : view);
    }

    private static Part part(Part.Form form, double a, double b, double c) {
        return new Part(form, new Point(0, 0, 0), null, new Point(a, b, c), 0, false);
    }

    /** One line can mean several parts: both eyes, or all petals of a flower. */
    private static List<Part> repeated(JsonNode part) {
        Part one = part(part);
        List<Part> result = new ArrayList<>(List.of(one));
        if (part.path("mirror").asBoolean(false)) {
            result.add(new Part(one.form(), mirrored(one.position()), mirrored(one.end()), one.size(), -one.turn(), one.carve(), one.look()));
        }
        int repeat = part.path("repeat").asInt(1);
        for (int i = 1; i < repeat; i++) {
            double angle = 2 * Math.PI * i / repeat;
            result.add(new Part(one.form(), turned(one.position(), angle), turned(one.end(), angle), one.size(), one.turn() + Math.toDegrees(angle),
                    one.carve(), one.look()));
        }
        return result;
    }

    private static Point mirrored(Point point) {
        return new Point(-point.x(), point.y(), point.z());
    }

    private static Point turned(Point point, double angle) {
        return new Point(point.x() * Math.cos(angle) - point.y() * Math.sin(angle), point.x() * Math.sin(angle) + point.y() * Math.cos(angle), point.z());
    }

    private static Part part(JsonNode part) {
        String kind = part.path("form").asString("ball");
        Part.Form form = switch (kind) {
            case "box" -> Part.Form.BOX;
            case "limb" -> Part.Form.LIMB;
            case "cone" -> Part.Form.CONE;
            case "ring" -> Part.Form.RING;
            case "cylinder" -> Part.Form.CYLINDER;
            default -> Part.Form.BALL;
        };
        Point at = point(part.path("at"), 0);
        // A size with a single number means that all edges are equal.
        JsonNode size = part.path("size");
        Point measured = size.isNumber() ? new Point(size.asDouble(), size.asDouble(), size.asDouble())
                : point(size, size.isMissingNode() ? 0.2 : number(size.path(0), 0.2));
        Point end = part.has("to") ? point(part.path("to"), 0) : at;
        if (kind.equals("cone") && !part.has("to")) {
            end = new Point(at.x(), at.y() + 2 * measured.x(), at.z());
        }
        if (kind.equals("cone") && size.isNumber()) {
            measured = new Point(measured.x(), 0.02, 0);
        }
        Look look = new Look(words(part.path("name"), LONGEST_LABEL), Palette.number(color(part)), textOrNull(part, "liquid"));
        return new Part(form, at, end, measured, part.path("turn").asDouble(0), part.path("cut").asBoolean(false), look);
    }

    private static Point point(JsonNode values, double missing) {
        return new Point(number(values.path(0), missing), number(values.path(1), missing), number(values.path(2), missing));
    }

    private static double number(JsonNode value, double missing) {
        return value.isNumber() ? Math.clamp(value.asDouble(), -2, 2) : missing;
    }

    // ---- Single fields

    private Behavior behavior(JsonNode line, String written) {
        if (!line.has("does")) {
            return null;
        }
        String around = textOrNull(line, "around");
        return new Behavior(strings(line.path("does")), around == null ? null : name(around, written), line.path("speed").asDouble(1));
    }

    private Timing timing(JsonNode line, String written) {
        List<String> once = strings(line.path("once")).stream().limit(2).map(one -> name(one, written)).toList();
        return new Timing(strings(line.path("when")), once, line.has("after") ? line.path("after").asDouble() : null,
                line.has("until") ? line.path("until").asDouble() : null);
    }

    private static Paint paint(JsonNode line) {
        return new Paint(color(line), textOrNull(line, "liquid"));
    }

    private static String color(JsonNode line) {
        return Palette.color(line.path("color").asString("white"));
    }

    /** @param missing what counts if the field is not there. Null is null: then the page decides. */
    private static Motion motion(JsonNode line, String field, Double missing) {
        JsonNode value = line.path(field);
        if (value.isNumber()) {
            return Motion.fixed(value.asDouble());
        }
        return value.isString() ? new Motion(Formula.parse(value.asString(), VARIABLES).steps()) : missing == null ? null : Motion.fixed(missing);
    }

    private static List<String> strings(JsonNode values) {
        return values.isArray() ? values.valueStream().map(one -> one.asString("")).filter(one -> !one.isBlank()).toList() : List.of();
    }

    private static String textOrNull(JsonNode line, String field) {
        return line.has(field) ? line.path(field).asString() : null;
    }

    private static String words(JsonNode value, int longest) {
        return value.isString() || value.isNumber() ? shortened(value.asString(), longest) : null;
    }

    private static String shortened(String text, int longest) {
        String stripped = text.strip();
        return stripped.length() <= longest ? stripped : stripped.substring(0, longest - 1).strip() + "…";
    }
}
