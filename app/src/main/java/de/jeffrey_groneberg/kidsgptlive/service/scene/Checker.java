package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.jeffrey_groneberg.kidsgptlive.service.shape.Formula;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Checks every line of a scene against the {@link Grammar}, in less than a millisecond. Clear slips are corrected at once.
 * What is not clear is refused with a reason that a language model can understand, so that it can repair the line.
 */
final class Checker {
    /** "colour" is "color", but "row" is not "bow". */
    private static final double SIMILAR = 0.34;
    private static final String[] VARIABLES = {"t", "s", "i", "n"};

    /** These only refine something. Without them a line still shows the right thing. */
    private static final Set<Grammar.Type> FINE_WITHOUT = EnumSet.of(Grammar.Type.CHOICE, Grammar.Type.CHOICES, Grammar.Type.NUMBER,
            Grammar.Type.FLAG, Grammar.Type.COLOR);

    private final List<String> notes = new ArrayList<>();

    /** What was corrected since the last question. It shows what the director has not understood. */
    List<String> takeNotes() {
        List<String> result = List.copyOf(notes);
        notes.clear();
        return result;
    }

    /**
     * @return the line with everything corrected
     * @throws IllegalArgumentException with a reason, when it cannot be understood
     */
    ObjectNode check(JsonNode line) {
        if (!line.isObject()) {
            throw new IllegalArgumentException("Every line has to be one JSON object");
        }
        return check(line, elementOf(line));
    }

    ObjectNode check(JsonNode line, Grammar.Element element) {
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        for (Map.Entry<String, JsonNode> entry : line.properties()) {
            if (entry.getValue().isNull()) {
                continue;
            }
            if (entry.getKey().equals(element.name())) {
                result.set(element.name(), value(element.name(), element.nameType(), entry.getValue(), null));
                continue;
            }
            Grammar.Field field = element.fields().get(entry.getKey());
            if (field == null) {
                Optional<String> meant = mostSimilar(entry.getKey(), element.fields().keySet());
                if (meant.isEmpty() || line.has(meant.get())) {
                    notes.add("\"" + element.name() + "\" has no field \"" + entry.getKey() + "\"");
                    continue;
                }
                notes.add("field \"" + entry.getKey() + "\" was read as \"" + meant.get() + "\"");
                field = element.fields().get(meant.get());
            }
            try {
                result.set(field.name(), value(field.name(), field.type(), entry.getValue(), field));
            } catch (IllegalArgumentException e) {
                if (!FINE_WITHOUT.contains(field.type())) {
                    throw e;
                }
                notes.add(e.getMessage());
            }
        }
        return result;
    }

    private Grammar.Element elementOf(JsonNode line) {
        // "label" and "lens" are also fields, so they only are the element if nothing else is.
        Optional<Grammar.Element> element = line.propertyNames().stream().map(Grammar.elements()::get).filter(Objects::nonNull)
                .min(Comparator.comparing(one -> List.of("lens", "label").indexOf(one.name())));
        if (element.isPresent()) {
            return element.get();
        }
        String first = line.propertyNames().stream().findFirst().orElse("");
        return mostSimilar(first, Grammar.elements().keySet()).map(Grammar.elements()::get).orElseThrow(() -> new IllegalArgumentException(
                "A line begins with one of " + Grammar.elements().keySet() + ", not with \"" + first + "\""));
    }

    private JsonNode value(String name, Grammar.Type type, JsonNode value, Grammar.Field field) {
        return switch (type) {
            case NUMBER -> number(name, value, field);
            case FORMULA -> formula(name, value);
            case FLAG -> JsonNodeFactory.instance.booleanNode(value.asBoolean(!value.asString("").equalsIgnoreCase("false")));
            case TEXT, NAME -> text(name, value);
            case TEXTS -> texts(name, value);
            case CHOICE -> JsonNodeFactory.instance.stringNode(choice(name, value.isArray() ? value.path(0) : value, field.choices()));
            case CHOICES -> {
                ArrayNode result = JsonNodeFactory.instance.arrayNode();
                for (JsonNode one : value.isArray() ? value : List.of(value)) {
                    result.add(choice(name, one, field.choices()));
                }
                yield result;
            }
            case NAMES -> texts(name, value);
            case PLACE -> place(name, value);
            case TARGET -> target(name, value);
            case TARGETS -> targets(name, value);
            case POINT -> point(name, value);
            case COLOR -> {
                Palette.color(value.asString(""));
                yield value;
            }
            case FORM -> value;
        };
    }

    private JsonNode number(String name, JsonNode value, Grammar.Field field) {
        double number = value.isNumber() ? value.asDouble() : Formula.parse(value.asString("")).value();
        if (field == null) {
            return JsonNodeFactory.instance.numberNode(number);
        }
        double possible = Math.clamp(number, field.least(), field.most());
        if (possible != number) {
            notes.add("\"" + name + "\" has to be from " + field.least() + " to " + field.most());
        }
        return JsonNodeFactory.instance.numberNode(possible);
    }

    private static JsonNode formula(String name, JsonNode value) {
        if (value.isNumber()) {
            return value;
        }
        try {
            Formula.parse(value.asString(""), VARIABLES);
            return value;
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("\"" + name + "\": " + e.getMessage());
        }
    }

    private static JsonNode text(String name, JsonNode value) {
        String text = value.asString("").strip();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("\"" + name + "\" needs a text");
        }
        return JsonNodeFactory.instance.stringNode(text);
    }

    private static JsonNode texts(String name, JsonNode value) {
        ArrayNode result = JsonNodeFactory.instance.arrayNode();
        for (JsonNode one : value.isArray() ? value : List.of(value)) {
            result.add(text(name, one));
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("\"" + name + "\" is empty");
        }
        return result;
    }

    private String choice(String name, JsonNode value, List<String> choices) {
        String wanted = value.asString("").strip().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        if (choices.contains(wanted)) {
            return wanted;
        }
        String meant = mostSimilar(wanted, choices).orElseThrow(() ->
                new IllegalArgumentException("\"" + name + "\" cannot be \"" + wanted + "\". Possible is " + choices));
        notes.add("\"" + name + "\" cannot be \"" + wanted + "\", it was read as \"" + meant + "\"");
        return meant;
    }

    /** [where, name]. Words that are no direction are points of a sculpture, and the page looks for them. */
    private ArrayNode place(String name, JsonNode value) {
        if (value.isString()) {
            // "above earth"
            String text = value.asString().strip();
            for (String where : Grammar.WHERE) {
                if (text.toLowerCase(Locale.ROOT).startsWith(where + " ")) {
                    notes.add("\"" + name + "\" has to be [where, name]");
                    return JsonNodeFactory.instance.arrayNode().add(where).add(text.substring(where.length()).strip());
                }
            }
        }
        if (value.path(1).isArray()) {
            return place(name, value.path(1));
        }
        if (!value.isArray() || value.size() != 2 || !value.path(0).isString() || !value.path(1).isString()) {
            throw new IllegalArgumentException("\"" + name + "\" has to be [where, name of a thing], for example [\"above\",\"earth\"]");
        }
        String where = value.path(0).asString().strip().toLowerCase(Locale.ROOT);
        String known = Grammar.WHERE.contains(where) ? where : Grammar.WHERE.stream().filter(one -> one.replace(" of", "").equals(where)).findFirst().orElse(where);
        return JsonNodeFactory.instance.arrayNode().add(known).add(value.path(1).asString().strip());
    }

    private static JsonNode point(String name, JsonNode value) {
        if (value.isNumber()) {
            return value;
        }
        if (value.isArray() && value.size() >= 1 && value.size() <= 3 && value.valueStream().allMatch(JsonNode::isNumber)) {
            return value;
        }
        throw new IllegalArgumentException("\"" + name + "\" has to be numbers, for example [0,0.5,0]");
    }

    /** A single place is also a list. */
    private JsonNode targets(String name, JsonNode value) {
        boolean single = value.isString() || value.isArray() && value.size() == 2 && !value.path(0).isArray()
                && (value.path(0).isNumber() || Grammar.WHERE.contains(value.path(0).asString("").toLowerCase(Locale.ROOT)));
        ArrayNode result = JsonNodeFactory.instance.arrayNode();
        for (JsonNode one : single ? List.of(value) : value) {
            result.add(target(name, one));
        }
        return result;
    }

    private JsonNode target(String name, JsonNode value) {
        if (value.isString()) {
            return text(name, value);
        }
        if (value.isArray() && value.size() == 2 && value.path(0).isNumber() && value.path(1).isNumber()) {
            return value;
        }
        if (value.isArray() && value.size() == 2 && value.path(0).isString() && value.path(1).isString()) {
            return place(name, value);
        }
        if (value.path(1).isArray()) {
            // ["above",["mouth","child"]]: the point itself is what matters.
            return target(name, value.path(1));
        }
        throw new IllegalArgumentException("\"" + name + "\" has to be a name, [where, name] or [x, y]");
    }

    /** The word that is meant, if only a letter or two are different. */
    static Optional<String> mostSimilar(String word, Collection<String> words) {
        String wanted = word.toLowerCase(Locale.ROOT);
        return words.stream().filter(one -> difference(wanted, one.toLowerCase(Locale.ROOT)) <= SIMILAR)
                .min(Comparator.comparingDouble(one -> difference(wanted, one.toLowerCase(Locale.ROOT))));
    }

    /** Several words that could help to find the right one. */
    static List<String> similar(String word, Collection<String> words, int most) {
        String wanted = word.toLowerCase(Locale.ROOT);
        Set<String> result = new LinkedHashSet<>();
        words.stream().filter(one -> one.contains(wanted) || wanted.contains(one)).limit(most).forEach(result::add);
        words.stream().sorted(Comparator.comparingDouble(one -> difference(wanted, one))).limit(most).forEach(result::add);
        return result.stream().limit(most).toList();
    }

    /** How many letters have to be changed (Levenshtein), as a part of the word. */
    static double difference(String a, String b) {
        int[] before = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            before[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int[] now = new int[b.length() + 1];
            now[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                now[j] = Math.min(Math.min(now[j - 1], before[j]) + 1, before[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            before = now;
        }
        return before[b.length()] / (double) Math.max(1, Math.max(a.length(), b.length()));
    }
}
