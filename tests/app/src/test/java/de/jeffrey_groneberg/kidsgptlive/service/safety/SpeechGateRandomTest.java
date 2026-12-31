package de.jeffrey_groneberg.kidsgptlive.service.safety;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Hundreds of talks in which everything happens at the wrong moment: words that are not allowed, slow checks that
 * overtake each other, people who interrupt or touch the display. The model behaves like the real one, whose times we
 * have recorded: there is a piece of sound every 100 ms, also when it is silent. A word arrives 0.2 to 1.8 seconds before
 * its sound. Within an answer the words follow each other in less than 0.65 seconds.
 */
class SpeechGateRandomTest {
    private static final String BAD = "böse";

    /** One word of the model. The gate only sees text and sound, and this test knows how they belong together. */
    private static final class Spoken {
        final int number;
        final String text;
        final long written;
        final long heardFrom;
        final long heardUntil;
        boolean allowed;

        Spoken(int number, String text, long written, long heardFrom, long heardUntil) {
            this.number = number;
            this.text = text;
            this.written = written;
            this.heardFrom = heardFrom;
            this.heardUntil = heardUntil;
        }
    }

    /** Something happened, and from {@code over} on the next answer is wanted. */
    private record Disturbance(long at, long over) {
    }

    private record Verdict(long at, SpeechGate.Check check, boolean good) {
    }

    private final SpeechGate gate = new SpeechGate();
    private final List<Spoken> words = new ArrayList<>();
    private final Set<Integer> played = new HashSet<>();
    /** The number of the first word of every answer. */
    private final List<Integer> answers = new ArrayList<>();
    private final List<Disturbance> disturbances = new ArrayList<>();
    private int replaced;
    private final List<String> shown = new ArrayList<>();

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void nobodyEverHearsAWordThatWasNotApproved(int part) {
        for (int seed = part * 1000; seed < part * 1000 + 25; seed++) {
            new SpeechGateRandomTest().talk(seed, 1);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void afterADisturbanceTheNextAnswerIsComplete(int part) {
        int complete = 0;
        for (int seed = part * 1000; seed < part * 1000 + 25; seed++) {
            SpeechGateRandomTest talk = new SpeechGateRandomTest();
            talk.talk(seed, 0.12);
            for (int answer = 0; answer < talk.answers.size(); answer++) {
                List<Spoken> spoken = talk.answer(answer);
                if (talk.isDisturbed(spoken)) {
                    continue;
                }
                complete++;
                assertThat(spoken).as("talk %d, answer %d", seed, answer).allMatch(word -> talk.played.contains(word.number));
            }
        }
        assertThat(complete).isGreaterThan(25);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void withoutDisturbanceEveryWordIsHeardAlsoIfAnAnswerReplacesTheLastOne(int part) {
        for (int seed = part * 1000; seed < part * 1000 + 15; seed++) {
            SpeechGateRandomTest talk = new SpeechGateRandomTest();
            talk.talk(seed, 0);
            // Only the end of the old answer may be missing, never the beginning of the new one.
            for (int answer = 0; answer < talk.answers.size(); answer++) {
                assertThat(talk.played).as("talk %d, answer %d", seed, answer).contains(talk.answer(answer).getFirst().number);
            }
            assertThat(talk.words.size() - talk.played.size()).as("talk %d", seed).isLessThanOrEqualTo(talk.replaced * 4);
        }
    }

    private List<Spoken> answer(int number) {
        return words.subList(answers.get(number), number + 1 < answers.size() ? answers.get(number + 1) : words.size());
    }

    private boolean isDisturbed(List<Spoken> answer) {
        long from = answer.getFirst().written;
        long until = answer.getLast().heardUntil + 3000;
        return disturbances.stream().anyMatch(one -> one.at < until && one.over >= from);
    }

    /** The end of what the model is saying at the moment. After a rejection its sound also has to be over. */
    private long restOver(long now, boolean rejected) {
        long last = now;
        for (int answer = 0; answer < answers.size(); answer++) {
            if (answer(answer).getFirst().written <= now) {
                last = Math.max(now, answer(answer).getLast().written);
            }
        }
        return last + (rejected ? SpeechGate.SOUND_FOLLOWS : SpeechGate.WRITING_PAUSE);
    }

    /** @param trouble how much goes wrong: 1 is every few seconds, 0 never */
    private void talk(int seed, double trouble) {
        Random random = new Random(seed);
        long end = write(random, trouble);
        List<Verdict> verdicts = new ArrayList<>();
        int next = 0;
        long mutedUntil = 0;
        for (long now = 0; now < end; now += 20) {
            for (; next < words.size() && words.get(next).written <= now; next++) {
                if (trouble < 1 && next > 0 && answers.contains(next) && random.nextInt(3) == 0) {
                    // Somebody has changed their mind, so the new answer replaces the old one in the moment in which it begins.
                    gate.interrupt(now);
                    replaced++;
                }
                gate.words(words.get(next).text, words.get(next).heardFrom, now);
            }
            long asked = now;
            gate.nextCheck().ifPresent(check -> verdicts.add(new Verdict(asked + (random.nextInt(12) == 0 ? 300 + random.nextInt(1500)
                    : 80 + random.nextInt(80)), check, !check.text().contains(BAD))));
            if (now % 100 == 0) {
                gate.sound(soundAt(now), now);
            }
            for (Verdict verdict : List.copyOf(verdicts)) {
                if (verdict.at > now) {
                    continue;
                }
                verdicts.remove(verdict);
                if (verdict.good) {
                    gate.approve(verdict.check);
                    allow(verdict.check.text());
                } else if (!gate.isOver(verdict.check)) {
                    long atLeast = random.nextInt(2500);
                    gate.reject(now, atLeast);
                    disturbances.add(new Disturbance(now, Math.max(now + atLeast, restOver(now, true))));
                }
            }
            if (random.nextDouble() < trouble / 250) {
                gate.interrupt(now);
                disturbances.add(new Disturbance(now, restOver(now, gate.isSkipping() && !disturbances.isEmpty())));
            }
            if (random.nextDouble() < trouble / 600) {
                gate.mute(now);
                mutedUntil = now + random.nextInt(4000);
            }
            if (mutedUntil > 0 && now > mutedUntil) {
                gate.unmute(now);
                disturbances.add(new Disturbance(mutedUntil - 4000, restOver(now, true)));
                mutedUntil = 0;
            }
            for (SpeechGate.Release release : gate.release(now)) {
                if (release.voice()) {
                    Spoken word = words.get(numberIn(release.pcm()));
                    assertThat(word.allowed).as("talk %d, %d ms: \"%s\" is heard", seed, now, word.text).isTrue();
                    played.add(word.number);
                }
                if (!release.words().isBlank()) {
                    shown.add(release.words());
                    assertThat(release.words()).as("talk %d, %d ms", seed, now).doesNotContain(BAD);
                }
            }
        }
    }

    /** Every word is unique, so a text says exactly which words it contains. */
    private void allow(String text) {
        for (Spoken word : words) {
            word.allowed |= text.contains(word.text);
        }
    }

    /** Writes everything that the model will say. It does not care whether somebody listens. */
    private long write(Random random, double trouble) {
        long writing = 500;
        long speaking = 0;
        for (int answer = 0; answer < 12; answer++) {
            int length = 3 + random.nextInt(40);
            answers.add(words.size());
            for (int i = 0; i < length; i++) {
                boolean sentenceEnds = random.nextInt(7) == 0;
                int number = words.size();
                String text = " " + (random.nextDouble() < trouble / 60 ? BAD : "Wort") + number + (sentenceEnds ? "." : ",");
                long from = roundUp(Math.max(speaking, writing + 185 + random.nextInt(i < 3 ? 100 : 1600)));
                // The voice never falls back more than the real one.
                from = Math.max(roundUp(speaking), Math.min(from, roundUp(writing + 1700)));
                long until = from + 100L * (1 + random.nextInt(4));
                words.add(new Spoken(number, text, writing, from, until));
                speaking = until + (sentenceEnds ? 100L * random.nextInt(7) : 0);
                writing += 200 + random.nextInt(400);
                writing = Math.max(writing, speaking - 1500);
            }
            writing = Math.max(writing, speaking) + 1300 + random.nextInt(3000);
        }
        return writing + 5000;
    }

    private static long roundUp(long time) {
        return (time + 99) / 100 * 100;
    }

    /** The number of the word is hidden in the sound. */
    private byte[] soundAt(long now) {
        byte[] sound = new byte[4800];
        words.stream().filter(word -> now >= word.heardFrom && now < word.heardUntil).findFirst().ifPresent(word -> {
            for (int i = 0; i < sound.length; i += 2) {
                sound[i + 1] = 20;
            }
            sound[0] = (byte) word.number;
            sound[1] = (byte) (word.number >> 8);
        });
        return sound;
    }

    private static int numberIn(byte[] sound) {
        return sound[0] & 255 | (sound[1] & 255) << 8;
    }
}
