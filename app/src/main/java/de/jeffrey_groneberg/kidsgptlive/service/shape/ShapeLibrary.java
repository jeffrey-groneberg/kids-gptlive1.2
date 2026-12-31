package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.dao.LearnedShapeDao;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.LearnedShape;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The finished sculptures: those that come with the app, and those that were made for this family. */
@Component
class ShapeLibrary {
    private final Map<String, KnownShape> entries = new LinkedHashMap<>();
    private final List<KnownShape> unpainted = new ArrayList<>();
    private final List<KnownShape> builtIn;
    private final LearnedShapeDao learned;

    ShapeLibrary(JsonMapper json, LearnedShapeDao learned) throws IOException {
        this.learned = learned;
        try (InputStream file = resource("shapes.json").getInputStream()) {
            for (KnownShape entry : json.readValue(file, KnownShape[].class)) {
                if (resource(entry.id() + ".png").exists()) {
                    entries.put(entry.id(), entry);
                } else {
                    unpainted.add(entry);
                }
            }
        }
        this.builtIn = List.copyOf(entries.values());
        learned.findKnown().forEach(entry -> entries.putIfAbsent(entry.id(), entry));
    }

    /** With the class loader of this class, because threads of libraries may have one that cannot see our files. */
    private static ClassPathResource resource(String name) {
        return new ClassPathResource("shapes/" + name, ShapeLibrary.class.getClassLoader());
    }

    /** The sculptures that every home has. */
    List<KnownShape> builtIn() {
        return builtIn;
    }

    synchronized List<KnownShape> all() {
        return List.copyOf(entries.values());
    }

    /** Shapes from the list that nobody has painted yet, see {@link LibraryPainter}. */
    List<KnownShape> unpainted() {
        return List.copyOf(unpainted);
    }

    synchronized Optional<KnownShape> byId(String id) {
        return Optional.ofNullable(entries.get(id));
    }

    /** The sculpture as a PNG picture with a transparent background. */
    byte[] picture(String id) throws IOException {
        ClassPathResource file = resource(id + ".png");
        if (file.exists()) {
            return file.getContentAsByteArray();
        }
        return learned.findById(id).map(LearnedShape::getPicture).orElseThrow(() -> new IOException("The sculpture " + id + " has no picture"));
    }

    /** Keeps a new sculpture for good, so that it is there at once the next time. */
    synchronized void learn(String id, String look, byte[] png) {
        learned.save(new LearnedShape(id, look, png));
        entries.put(id, new KnownShape(id, look));
    }
}
