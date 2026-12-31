package de.jeffrey_groneberg.kidsgptlive.model.shape;

import java.util.List;
import java.util.Map;

/**
 * A finished sculpture in the library.
 *
 * @param id     English name with hyphens, for example "hot-air-balloon". Language models choose sculptures by it.
 * @param look   what the image model has to sculpt
 * @param seen   what can really be seen, in a few words, for example "sitting, from the side, looks to the right"
 * @param points places with a name, for example the mouth of a shark, each as x and y from -1 to 1
 */
public record KnownShape(String id, String look, String seen, Map<String, List<Double>> points) {
    public KnownShape {
        points = points == null ? Map.of() : points;
    }

    public KnownShape(String id, String look) {
        this(id, look, null, Map.of());
    }
}
