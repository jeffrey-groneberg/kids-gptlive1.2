package de.jeffrey_groneberg.kidsgptlive.service.port;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Short helpers for writing the JSON schemas that tell the text model what its answer has to look like. */
public final class JsonSchema {
    private JsonSchema() {
    }

    public static Map<String, Object> text(String description) {
        return Map.of("type", "string", "description", description);
    }

    public static Map<String, Object> flag(String description) {
        return Map.of("type", "boolean", "description", description);
    }

    public static Map<String, Object> integer(String description) {
        return Map.of("type", "integer", "description", description);
    }

    /** One of the given words. */
    public static Map<String, Object> choice(String description, List<String> values) {
        return Map.of("type", "string", "description", description, "enum", values);
    }

    public static Map<String, Object> list(Map<String, Object> items, String description) {
        return Map.of("type", "array", "description", description, "items", items);
    }

    /** An object: name, schema, name, schema and so on. Every field is required. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(Object... namesAndSchemas) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (int i = 0; i < namesAndSchemas.length; i += 2) {
            properties.put((String) namesAndSchemas[i], (Map<String, Object>) namesAndSchemas[i + 1]);
        }
        return Map.of(
                "type", "object",
                "properties", properties,
                "required", List.copyOf(properties.keySet()),
                "additionalProperties", false);
    }
}
