package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * A tool for developers, not part of the running app: records the sentences from {@code clips.json} that have no sound
 * file yet. To record one again, delete its file. Start it with
 * {@code mvn spring-boot:run -Dspring-boot.run.profiles=record-clips}.
 */
@Component
@Profile("record-clips")
class ClipRecorder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(ClipRecorder.class);
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final int MOST_ATTEMPTS = 6;
    private static final int QUIET = 250;
    private static final String SPEAKER = """
            You are a narrator. Read every text you get aloud in %s, exactly word for word, warmly, calmly and kindly, for \
            children. Add nothing and leave nothing out. Say nothing else.""";

    private final VoiceModel voiceModel;
    private final Clips clips;

    ClipRecorder(VoiceModel voiceModel, Clips clips) {
        this.voiceModel = voiceModel;
        this.clips = clips;
    }

    @Override
    public void run(ApplicationArguments arguments) throws Exception {
        for (Language language : Language.values()) {
            for (var script : clips.in(language).scripts().entrySet()) {
                Path file = RESOURCES.resolve(Clips.folder(language) + script.getKey() + ".pcm");
                if (Files.notExists(file)) {
                    record(script.getValue().forTheRecording(), language, file);
                }
            }
        }
        System.exit(0);
    }

    private void record(String text, Language language, Path file) throws IOException, InterruptedException {
        for (int attempt = 1; attempt <= MOST_ATTEMPTS; attempt++) {
            Take take = new Take();
            VoiceModel.Conversation conversation = voiceModel.open(new VoiceModel.Instructions(SPEAKER.formatted(language.english()), ""), take);
            // Some sentences sound like an instruction to the model. Then it says nothing without this introduction.
            byte[] sound = take.listen(conversation, attempt == 1 ? text : "Now read exactly this aloud: \"" + text + "\"");
            conversation.close();
            if (letters(take.words.toString()).equals(letters(text))) {
                Files.write(file, sound);
                log.info("{} is recorded: {}", file.getFileName(), text);
                return;
            }
            log.info("Attempt {} was not exact: {}", attempt, take.words);
        }
        log.warn("{} is still missing", file.getFileName());
    }

    private static String letters(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** One attempt to record a sentence. */
    private static final class Take implements VoiceModel.Listener {
        private final StringBuffer words = new StringBuffer();
        private final ByteArrayOutputStream sound = new ByteArrayOutputStream();
        private volatile boolean ready;
        private volatile long lastWord = System.currentTimeMillis();

        byte[] listen(VoiceModel.Conversation conversation, String text) throws InterruptedException {
            while (!ready) {
                Thread.sleep(20);
            }
            conversation.say(null, text);
            lastWord = System.currentTimeMillis();
            while (System.currentTimeMillis() - lastWord < (words.isEmpty() ? 12_000 : 3000)) {
                conversation.hear(new byte[100 * Clips.BYTES_PER_MS]);
                Thread.sleep(100);
            }
            synchronized (sound) {
                return withoutSilence(sound.toByteArray());
            }
        }

        private static byte[] withoutSilence(byte[] pcm) {
            int start = 0;
            int end = pcm.length - 2;
            while (start < end && Math.abs(sample(pcm, start)) < QUIET) {
                start += 2;
            }
            while (end > start && Math.abs(sample(pcm, end)) < QUIET) {
                end -= 2;
            }
            int margin = 60 * Clips.BYTES_PER_MS;
            return Arrays.copyOfRange(pcm, Math.max(0, start - margin), Math.min(pcm.length, end + 2 + margin));
        }

        private static int sample(byte[] pcm, int at) {
            return (short) (pcm[at] & 255 | pcm[at + 1] << 8);
        }

        @Override
        public void onReady() {
            ready = true;
        }

        @Override
        public void onSound(byte[] piece) {
            synchronized (sound) {
                sound.writeBytes(piece);
            }
        }

        @Override
        public void onSpoken(String text, long start, long end) {
            words.append(text);
            lastWord = System.currentTimeMillis();
        }

        @Override
        public void onHeard(String text) {
            // Nobody speaks here.
        }

        @Override
        public void onRequest(String requestId) {
            // Nothing to do.
        }

        @Override
        public void onBlocked() {
            log.warn("The filter has stopped the recording");
        }

        @Override
        public void onClosed(String reason) {
            ready = true;
        }
    }
}
