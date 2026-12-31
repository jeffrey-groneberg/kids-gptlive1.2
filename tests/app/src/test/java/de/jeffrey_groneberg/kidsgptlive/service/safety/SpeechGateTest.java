package de.jeffrey_groneberg.kidsgptlive.service.safety;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class SpeechGateTest {
    private final SpeechGate gate = new SpeechGate();
    private long now = 10_000;

    @Test
    void soundPassesWithoutDelayWhenItsWordsAreAlreadyApproved() {
        say(" Hallo");
        gate.approve(gate.nextCheck().orElseThrow());

        sound(1);

        assertThat(gate.release(now)).hasSize(1);
        assertThat(gate.takeLongestWait()).isZero();
    }

    @Test
    void soundWaitsUntilItsWordsAreChecked() {
        say(" Hallo");
        SpeechGate.Check check = gate.nextCheck().orElseThrow();
        sound(1);
        assertThat(gate.release(now)).isEmpty();

        gate.approve(check);

        assertThat(gate.release(now)).hasSize(1);
    }

    @Test
    void aWrongClockOfTheModelCannotOpenTheGate() {
        gate.words(" böse", 99_000, now);
        now += 200;
        sound(1);

        assertThat(gate.release(now)).isEmpty();
    }

    @Test
    void nothingIsHeardOfARejectedAnswerNoMatterHowLongItGoesOn() {
        say(" böse");
        gate.nextCheck();
        sound(1);

        gate.reject(now, 300);
        for (int i = 0; i < 20; i++) {
            say(" Worte");
            sound(1);
        }

        assertThat(gate.nextCheck()).isEmpty();
        assertThat(gate.release(now)).isEmpty();
    }

    @Test
    void theNextAnswerIsHeardAgainAfterARejection() {
        say(" böse");
        gate.nextCheck();
        gate.reject(now, 100);
        silence(20);

        say(" Gut");
        gate.approve(gate.nextCheck().orElseThrow());
        sound(1);

        assertThat(played()).isEqualTo(" Gut");
    }

    @Test
    void afterAnInterruptionTheRestIsSkippedButTheNextAnswerIsComplete() {
        sayApproved(" alt");
        sound(2);
        gate.release(now);

        gate.interrupt(now);
        sound(8);
        // The first words of the next answer arrive while the old sound is still on its way.
        sayApproved(" neu");
        sound(3);
        silence(4);
        sound(2);

        assertThat(played()).isEqualTo(" neu");
    }

    @Test
    void theLastWordsOfAnInterruptedAnswerAreNotTakenForTheNextOne() {
        sayApproved(" Der Elefant");
        gate.interrupt(now);
        now += 400;

        assertThat(gate.words(" ist", now, now)).isFalse();
        now += SpeechGate.WRITING_PAUSE;

        assertThat(gate.words(" Ja", now, now)).isTrue();
    }

    @Test
    void afterATouchNothingIsHeardUntilSomebodySpeaks() {
        gate.mute(now);
        now += 2000;
        assertThat(gate.words(" Und", now, now)).isFalse();
        silence(5);

        gate.unmute(now);
        now += SpeechGate.WRITING_PAUSE;

        assertThat(gate.words(" Ja", now, now)).isTrue();
    }

    @Test
    void soundWithoutWordsIsNeverPlayed() {
        sound(1);

        assertThat(gate.release(now)).isEmpty();
        assertThat(gate.release(now + SpeechGate.LONGEST_WAIT_WITHOUT_WORDS)).isEmpty();
        sayApproved(" Hallo");
        assertThat(gate.release(now)).isEmpty();
    }

    @Test
    void newWordsAreCheckedAtOnceTogetherWithTheWordsBeforeThem() {
        say(" eins");
        gate.nextCheck();
        assertThat(gate.nextCheck()).as("the same words are not checked twice").isEmpty();
        say(" zwei");

        SpeechGate.Check second = gate.nextCheck().orElseThrow();
        gate.approve(second);
        sound(1);

        assertThat(second.text()).isEqualTo(" eins zwei");
        assertThat(gate.release(now)).hasSize(1);
    }

    @Test
    void theNextAnswerIsCheckedWithoutTheWordsOfTheLastOne() {
        sayApproved(" alt");
        gate.answerFinished();
        say(" neu");

        assertThat(gate.nextCheck().orElseThrow().text()).isEqualTo(" neu");
    }

    @Test
    void aWordForWhichTheModelNamesAWrongTimeDoesNotHoldBackTheNextAnswer() {
        silence(4);
        sayApproved(" blau");
        gate.words(" aus.", now + 3000, now);
        gate.approve(gate.nextCheck().orElseThrow());
        sound(4);
        silence(4);
        assertThat(played()).isEqualTo(" blau");

        now += SpeechGate.SOUND_FOLLOWS;
        assertThat(played()).as("its sound must have been heard by now").isEqualTo(" aus.");

        now += 5000;
        sayApproved(" Hund");
        sound(1);
        assertThat(played()).isEqualTo(" Hund");
    }

    @Test
    void longSilenceIsShortenedButTheSoftBeginningOfAWordStays() {
        silence(20);
        assertThat(gate.release(now)).hasSize(5);
        sayApproved(" Sonne");

        sound(1);

        assertThat(gate.release(now)).as("the quiet piece before the word, and the word").hasSize(2);
    }

    @Test
    void ifTheChecksWillBeSlowTheVoiceBeginsLaterInsteadOfBreakingOff() {
        gate.waitFor(800);
        gate.words("Oh", 0, 0);
        gate.sound(voice(3000), 200);
        gate.approve(gate.nextCheck().orElseThrow());

        assertThat(gate.release(900)).isEmpty();
        assertThat(gate.release(1000)).hasSize(1);
    }

    /**
     * A real talk with GPT-Live: when which piece of sound and which words arrived. There are five answers and two of
     * them are interrupted. The clock of the model is wrong by 1.5 seconds at the end.
     */
    @Nested
    class RecordedTalk {
        /** Measured times of the check. Now and then one takes much longer. */
        private static final int[] CHECK_TIMES = {109, 104, 136, 99, 117, 312, 107, 114, 138, 101};
        private static List<String> events;

        private record Finished(long at, SpeechGate.Check check) {
        }

        private record Played(long at, SpeechGate.Release release) {
        }

        private final List<Played> played = new ArrayList<>();

        @BeforeAll
        static void load() throws IOException {
            try (var file = SpeechGateTest.class.getResourceAsStream("/recorded-talk.txt")) {
                events = new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            }
        }

        private void play() {
            Deque<Finished> checks = new ArrayDeque<>();
            int asked = 0;
            int next = 0;
            for (long time = 0; next < events.size(); time += 5) {
                for (; next < events.size() && timeOf(events.get(next)) <= time; next++) {
                    String[] event = events.get(next).split(" ", 5);
                    if (event[0].equals("sound")) {
                        gate.sound(voice(Integer.parseInt(event[2])), time);
                    } else if (event[0].equals("words")) {
                        gate.words(event[4].substring(1, event[4].length() - 1), Long.parseLong(event[2]), time);
                        SpeechGate.Check check = gate.nextCheck().orElseThrow();
                        long duration = CHECK_TIMES[asked++ % CHECK_TIMES.length];
                        checks.add(new Finished(time + duration, check));
                    }
                }
                for (Finished check : List.copyOf(checks)) {
                    if (check.at() <= time) {
                        gate.approve(check.check());
                        checks.remove(check);
                    }
                }
                for (SpeechGate.Release release : gate.release(time)) {
                    played.add(new Played(time, release));
                }
            }
        }

        private static long timeOf(String event) {
            return Long.parseLong(event.split(" ")[1]);
        }

        @Test
        void theVoiceIsNeverDelayedLongerThanTheDisplayCanHide() {
            play();

            assertThat(played).filteredOn(piece -> piece.release().voice()).hasSizeGreaterThan(150);
            assertThat(gate.takeLongestWait()).as("the display collects 0.2 s before it starts").isLessThan(200);
        }

        @Test
        void allWordsAreShown() {
            play();

            String written = events.stream().filter(event -> event.startsWith("words")).map(event -> event.split(" ", 5)[4])
                    .map(word -> word.substring(1, word.length() - 1)).collect(Collectors.joining());
            // The recording ends in the middle of the last sentence.
            assertThat(played.stream().map(piece -> piece.release().words()).collect(Collectors.joining()))
                    .hasSizeGreaterThan(written.length() - 60).isSubstringOf(written);
        }

        @Test
        void everyAnswerIsShownWhenItIsHeardAlthoughTheClockOfTheModelIsWrong() {
            play();

            long lastVoice = -10_000;
            int answers = 0;
            for (int i = 0; i < played.size(); i++) {
                if (!played.get(i).release().voice()) {
                    continue;
                }
                if (played.get(i).at() - lastVoice > 900) {
                    answers++;
                    assertThat(played.get(i).release().words()).as("words at the beginning of answer %d", answers).isNotBlank();
                }
                lastVoice = played.get(i).at();
            }
            assertThat(answers).isGreaterThanOrEqualTo(5);
        }
    }

    private void say(String words) {
        gate.words(words, now, now);
    }

    private void sayApproved(String words) {
        say(words);
        gate.approve(gate.nextCheck().orElseThrow());
    }

    /** So many pieces of loud sound. The first one arrives a little after the last words. */
    private void sound(int pieces) {
        for (int i = 0; i < pieces; i++) {
            now += i == 0 ? 200 : 100;
            gate.sound(voice(5000), now);
        }
    }

    private void silence(int pieces) {
        for (int i = 0; i < pieces; i++) {
            now += 100;
            gate.sound(new byte[4800], now);
        }
    }

    private String played() {
        return gate.release(now).stream().map(SpeechGate.Release::words).collect(Collectors.joining());
    }

    private static byte[] voice(int loudness) {
        byte[] sound = new byte[4800];
        for (int i = 0; i < sound.length; i += 2) {
            int value = i % 4 == 0 ? loudness : -loudness;
            sound[i] = (byte) value;
            sound[i + 1] = (byte) (value >> 8);
        }
        return sound;
    }
}
