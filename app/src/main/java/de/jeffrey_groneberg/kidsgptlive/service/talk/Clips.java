package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sentences that were recorded once in the voice of the assistant. In serious moments, and when an answer is stopped,
 * nothing is left to a language model: everybody always hears exactly these words and can read them on the screen.
 *
 * <p>There is one folder for each language, such as {@code resources/clips/en}, with the sentences in {@code clips.json} and their
 * recordings next to it. After a change {@link ClipRecorder} records them again.
 */
@Component
class Clips {
    /**
     * A recorded sentence.
     *
     * @param text  what is written on the screen
     * @param sound 24 kHz, 16 bit, mono
     */
    record Clip(String text, byte[] sound) {
        long length() {
            return sound.length / BYTES_PER_MS;
        }

        /** This sentence and then another one, with a short pause. */
        Clip then(Clip next) {
            ByteArrayOutputStream both = new ByteArrayOutputStream();
            both.writeBytes(sound);
            both.writeBytes(new byte[PAUSE * BYTES_PER_MS]);
            both.writeBytes(next.sound);
            return new Clip(text + " " + next.text, both.toByteArray());
        }
    }

    /** @param spoken the text for the recording if it differs from the written one, for example for phone numbers */
    record Script(String text, String spoken) {
        String forTheRecording() {
            return spoken == null ? text : spoken;
        }
    }

    static final int BYTES_PER_MS = 48;
    private static final int PAUSE = 180;

    /** All sentences in one language. */
    static final class Sentences {
        private final Map<String, Script> scripts = new LinkedHashMap<>();
        private final Map<String, Clip> clips = new LinkedHashMap<>();

        private Sentences(JsonMapper json, String folder) throws IOException {
            try (InputStream file = new ClassPathResource(folder + "clips.json").getInputStream()) {
                json.readTree(file).properties().forEach(entry ->
                        scripts.put(entry.getKey(), json.treeToValue(entry.getValue(), Script.class)));
            }
            for (Map.Entry<String, Script> entry : scripts.entrySet()) {
                ClassPathResource sound = new ClassPathResource(folder + entry.getKey() + ".pcm");
                if (sound.exists()) {
                    clips.put(entry.getKey(), new Clip(entry.getValue().text(), sound.getContentAsByteArray()));
                }
            }
        }

        Map<String, Script> scripts() {
            return scripts;
        }

        Clip answerTo(Concern concern) {
            return clip(concern.name());
        }

        /** Says why an answer was stopped and what happens now. */
        Clip reason(Objection objection, boolean tryAgain, boolean child) {
            return clip(objection.name()).then(clip(tryAgain ? "then_better"
                    : child && !objection.betterPossible() && objection != Objection.UNCHECKED ? "then_adult" : "then_other"));
        }

        /** Somebody speaks, but no word can be recognized. */
        Clip notUnderstood() {
            return clip("not_understood");
        }

        /** The daily limit of the parents is used up. */
        Clip enough() {
            return clip("enough");
        }

        private Clip clip(String name) {
            Clip clip = clips.get(name.toLowerCase(Locale.ROOT));
            if (clip == null) {
                throw new IllegalStateException("The sentence " + name + " is not recorded");
            }
            return clip;
        }
    }

    private final Map<Language, Sentences> sentences = new EnumMap<>(Language.class);

    Clips(JsonMapper json) throws IOException {
        for (Language language : Language.values()) {
            sentences.put(language, new Sentences(json, folder(language)));
        }
    }

    static String folder(Language language) {
        return "clips/" + language.name().toLowerCase(Locale.ROOT) + "/";
    }

    Sentences in(Language language) {
        return sentences.get(language);
    }
}
