package de.jeffrey_groneberg.kidsgptlive.service.scene;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.ShapeSpec;
import de.jeffrey_groneberg.kidsgptlive.service.SafetyService;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService;
import de.jeffrey_groneberg.kidsgptlive.service.port.SceneModel;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lets a language model invent a scene, checks every line of it and passes it on at once. While the first things are
 * already visible, the model is still writing the rest.
 */
@Service
class Director implements SceneService {
    private static final Logger log = LoggerFactory.getLogger(Director.class);

    private static final int MOST_LINES = 34;
    /** So long the service answers fast after the last question, in milliseconds. */
    private static final long STAYS_WARM = 300_000;
    private static final SceneModel.Reader NOBODY = new SceneModel.Reader() {
        @Override
        public boolean line(String line) {
            return false;
        }

        @Override
        public Optional<String> criticism() {
            return Optional.empty();
        }
    };

    private final SceneModel model;
    private final ShapeService shapes;
    private final SafetyService safety;
    private final JsonMapper json;
    private final Opener opener;
    private final String rules;
    private volatile long lastAsked;
    private final ExecutorService helpers = Telemetry.threads();

    Director(SceneModel model, ShapeService shapes, SafetyService safety, JsonMapper json, Opener opener) {
        this.model = model;
        this.shapes = shapes;
        this.safety = safety;
        this.json = json;
        this.opener = opener;
        this.rules = Script.rules(shapes.builtIn());
    }

    @Override
    public Optional<Glance> glance(Moment moment) {
        return opener.glance(moment);
    }

    @Override
    public void warmUp(Moment moment) {
        if (System.currentTimeMillis() - lastAsked < STAYS_WARM) {
            return;
        }
        lastAsked = System.currentTimeMillis();
        try {
            model.invent(instructions(moment, shapes.library()), Script.request(moment), SceneModel.Thinking.QUICK, NOBODY);
        } catch (RuntimeException e) {
            log.debug("The director could not be warmed up: {}", e.getMessage());
        }
    }

    @Override
    public void direct(Moment moment, Audience audience) {
        lastAsked = System.currentTimeMillis();
        List<KnownShape> library = shapes.library();
        Set<String> names = library.stream().map(KnownShape::id).collect(Collectors.toSet());
        Rehearsal rehearsal = new Rehearsal(moment, audience, names);
        SceneModel.Thinking thinking = moment.hurried() ? SceneModel.Thinking.QUICK : SceneModel.Thinking.THOROUGH;
        model.invent(instructions(moment, library), Script.request(moment), thinking, rehearsal);
        rehearsal.finish();
    }

    private SceneModel.Instructions instructions(Moment moment, List<KnownShape> library) {
        List<KnownShape> learned = library.stream().filter(shape -> !shapes.builtIn().contains(shape)).toList();
        return Script.instructions(rules, moment, learned);
    }

    static Set<String> wordsOfTheAssistant(String talk) {
        return wordsOf(talk.lines().filter(line -> line.startsWith("Assistant")).map(line -> line.substring(line.indexOf(':') + 1)).collect(Collectors.joining(" ")));
    }

    private static Set<String> wordsOf(String text) {
        return Stream.of(text.toLowerCase().split("[^\\p{L}\\p{N}]+")).filter(word -> !word.isEmpty()).collect(Collectors.toSet());
    }

    /** One decision while it is being written. */
    private final class Rehearsal implements SceneModel.Reader {
        private final AgeGroup age;
        /** Has a check of its own. */
        private final Set<String> said;
        private final Audience audience;
        private final SceneReader reader;
        /** Several lines are checked at the same time, but they are shown in their order. */
        private CompletableFuture<Void> shown = CompletableFuture.completedFuture(null);
        /** Lines that are only visible together with a later one, for example the layers of a thing. */
        private final StringBuilder waiting = new StringBuilder();
        /** Lines that could not be understood, and why. */
        private final Map<String, String> refused = new LinkedHashMap<>();
        private boolean begun;
        private boolean complete;
        private int lines;

        private Rehearsal(Moment moment, Audience audience, Collection<String> names) {
            this.age = moment.age();
            this.said = wordsOfTheAssistant(moment.talk());
            this.audience = audience;
            this.reader = new SceneReader(new SceneReader.Forms() {
                @Override
                public ShapeService.Form prepare(ShapeSpec form) {
                    return shapes.prepare(form, age);
                }

                @Override
                public Collection<String> names() {
                    return names;
                }
            });
        }

        @Override
        public boolean line(String text) {
            if (!complete && text.strip().startsWith("{")) {
                read(text.strip());
            }
            return !complete && ++lines < MOST_LINES && audience.isWaiting();
        }

        private void read(String text) {
            try {
                JsonNode line = json.readTree(text);
                if (line.has("keep")) {
                    complete = begun = true;
                    audience.nothingChanges();
                } else if (line.has("none")) {
                    complete = begun = true;
                    audience.nothingToShow();
                } else if (line.has("idea")) {
                    audience.hasIdea(line.path("idea").asString(""));
                } else {
                    waiting.append(waiting.isEmpty() ? "" : "\n").append(text);
                    List<SceneElement> elements = reader.read(line);
                    show(elements);
                    reader.takeSculpture().ifPresent(sculpture ->
                            helpers.execute(() -> refine((SceneElement.Thing) elements.getLast(), sculpture, text)));
                    // Some answers begin again from the start. Everything after the length is a repetition.
                    complete = elements.stream().anyMatch(SceneElement.Length.class::isInstance);
                }
            } catch (JacksonException e) {
                refuse(text, "This is no correct JSON");
            } catch (IllegalArgumentException e) {
                refuse(text, e.getMessage());
            }
            note();
        }

        private void refuse(String text, String why) {
            log.info("A line of the scene was refused ({}): {}", why, text);
            refused.put(text, why);
            // It must not be in the script of what is visible.
            waiting.setLength(Math.max(0, waiting.length() - text.length()));
        }

        private void note() {
            reader.takeNotes().forEach(note -> {
                log.info("The scene was corrected: {}", note);
                audience.corrected(note);
            });
        }

        private void show(List<SceneElement> elements) {
            for (SceneElement element : elements) {
                String text = waiting.toString();
                waiting.setLength(0);
                CompletableFuture<Boolean> allowed = CompletableFuture.supplyAsync(() -> allowed(element), helpers);
                shown = shown.thenCombine(allowed, (before, yes) -> {
                    if (yes && audience.isWaiting()) {
                        if (!begun) {
                            begun = true;
                            audience.sceneBegins();
                        }
                        audience.show(element, text);
                    }
                    return null;
                });
            }
        }

        /** Most scenes need no correction. If one does, only the wrong lines are written again. */
        @Override
        public Optional<String> criticism() {
            show(reader.finish());
            refused.putAll(reader.withoutTarget());
            if (refused.isEmpty() || !audience.isWaiting()) {
                return Optional.empty();
            }
            refused.forEach((line, why) -> audience.corrected("refused: " + why + ": " + line));
            String mistakes = Script.criticism(refused);
            refused.clear();
            complete = false;
            return Optional.of(mistakes);
        }

        /** The rough form is already visible. The image model makes a real sculpture of it. */
        private void refine(SceneElement.Thing rough, SceneReader.Sculpture sculpture, String text) {
            try {
                ShapeService.Form form = shapes.sculpt(sculpture.name(), sculpture.look(), age);
                shown.join();
                if (audience.isWaiting()) {
                    audience.show(rough.finished(form.address(), form.spots()), text);
                }
            } catch (RuntimeException e) {
                // The rough form stays. That is no reason to disturb the talk.
                log.warn("The sculpture {} is missing: {}", sculpture.name(), e.getMessage());
            }
        }

        private boolean allowed(SceneElement element) {
            String words = SceneReader.wordsOf(element);
            if (words.isBlank() || said.containsAll(wordsOf(words))) {
                return true;
            }
            Optional<?> objection = safety.objectionTo(words, age);
            objection.ifPresent(why -> log.info("A text of the scene was left out ({}): {}", why, words));
            return objection.isEmpty();
        }

        private void finish() {
            show(reader.finish());
            note();
            try {
                shown.join();
            } catch (CompletionException e) {
                log.warn("The scene is not complete: {}", e.getMessage());
            }
            if (!audience.isWaiting()) {
                return;
            }
            if (begun) {
                audience.sceneIsComplete();
            } else {
                audience.nothingToShow();
            }
        }
    }
}
