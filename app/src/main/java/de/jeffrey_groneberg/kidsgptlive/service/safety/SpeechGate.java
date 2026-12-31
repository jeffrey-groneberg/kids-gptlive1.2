package de.jeffrey_groneberg.kidsgptlive.service.safety;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The gate between the voice of the model and the loudspeaker. Sound waits here until its words were checked.
 *
 * <p>The model sends sound in pieces of 100 ms and, separately, the words that are spoken. We measured how both fit
 * together: a word always arrives before its sound, at the beginning of an answer about 0.2 s and later up to 1.8 s.
 * That gives us the time for the check:
 *
 * <pre>
 *   words arrive  ->  {@link #nextCheck()}  ->  check takes about 0.1 s  ->  {@link #approve} or {@link #reject}
 *   sound arrives ->  waits in the queue    ->  {@link #release} plays what is approved
 * </pre>
 *
 * <p>So the rule is simple: sound may be played when all words that arrived clearly before it are approved. This also has
 * to hold when an answer ends in the middle, because its last sound and even some of its words are still on their way:
 *
 * <ul>
 *   <li>After an interruption nobody wants the rest any more. It is skipped, but its words are still checked, because
 *       nobody can know exactly where the old sound ends.
 *   <li>After a rejection the rest is not allowed. Its words are never checked again without the rejected ones, and
 *       nothing is played until all of their sound must have arrived.
 * </ul>
 *
 * <p>The model also says at which time a word is heard. <b>That time must not be used for safety</b>: the model leaves
 * out silence between two answers, but its clock goes on, so after some answers it is wrong by seconds. We use it only
 * to show the words on the screen together with their sound, and set it right again at the beginning of every answer.
 *
 * <p>The class knows nothing about threads, networks or models. It only decides, so it is easy to test.
 */
public final class SpeechGate {
    /** A word arrives at least this long before its sound. The shortest time we have measured was 185 ms. */
    static final long WORDS_ARE_EARLY = 150;
    /** Sound is only played if words came with it. This is the longest time between a word and the end of its sound. */
    static final long WORDS_BELONG_TO_SOUND = 5000;
    /** Sound without words may be earlier than its words by mistake. After this time it is thrown away. */
    static final long LONGEST_WAIT_WITHOUT_WORDS = 400;
    /** This is the longest time from a word to its sound that we have measured, and a little more. */
    static final long SOUND_FOLLOWS = 1900;
    /** Within an answer the words follow each other faster than this. The longest pause we have measured was 609 ms. */
    static final long WRITING_PAUSE = 700;
    /** A pause between sentences is kept up to this length. Longer silence is skipped. */
    private static final long LONGEST_PAUSE = 500;
    /** After such a pause a new sentence begins, and the clock of the words is set right. */
    private static final long NEW_SENTENCE = 300;
    /** A word is heard about this much later than the model says. */
    private static final long USUAL_DELAY = 300;
    private static final int SILENCE = 60;
    private static final int BYTES_PER_MS = 48;
    /** How many letters before the new words are checked as well, because meaning needs context. */
    private static final int CONTEXT = 220;

    private record Sound(byte[] pcm, long place, long arrived, boolean silent) {
        long length() {
            return pcm.length / BYTES_PER_MS;
        }
    }

    /** @param wanted false for the rest of an answer that was interrupted. It is only checked, not shown. */
    private record Word(String text, long time, long arrived, int number, boolean wanted) {
        boolean canBeHeard() {
            return text.chars().anyMatch(Character::isLetterOrDigit);
        }
    }

    /** Words that need a check. {@code upTo} is the number of the last word in the text. */
    public record Check(String text, int upTo) {
    }

    /** Sound that may be played, together with the words that are heard in it. The sound can be empty. */
    public record Release(byte[] pcm, String words, boolean voice) {
    }

    private final Deque<Sound> sounds = new ArrayDeque<>();
    private final Deque<Word> words = new ArrayDeque<>();
    /** The words that the next check has to contain: all that are not approved yet, and the ones before them. */
    private final Deque<Word> context = new ArrayDeque<>();
    private int newest;
    private int requestedUpTo;
    private int approvedUpTo;
    private int shownUpTo;
    private long soundLength;
    private long pause;
    /** So long the newest sound of the model has been silent. */
    private long silence;
    private long endOfVoice;
    /** The last piece of a long silence. The first sound often begins softly in it. */
    private Sound beforeSpeech;
    /** Place of a word in the sound = time of the model + clock. */
    private long clock = USUAL_DELAY;
    private long patience;
    /** The rest of an old answer is still arriving. */
    private boolean oldSound;
    private boolean oldWords;
    /** It was rejected, so nothing of it may be heard. */
    private boolean forbidden;
    private long skipUntil;
    private long lastWord = Long.MIN_VALUE / 2;
    private long lastForbidden;
    /** Checks up to this word belong to an answer that is over. */
    private int overUpTo;
    private long longestWait;

    /** A new piece of sound from the model. */
    public void sound(byte[] pcm, long now) {
        Sound sound = new Sound(pcm, soundLength, now, loudness(pcm) < SILENCE);
        soundLength += sound.length();
        silence = sound.silent() ? silence + sound.length() : 0;
        if (oldSound) {
            pause = sound.silent() ? pause + sound.length() : 0;
            if (now >= skipUntil && pause >= NEW_SENTENCE && (!forbidden || now >= lastForbidden + SOUND_FOLLOWS)) {
                oldSound = forbidden = false;
            }
            return;
        }
        sounds.add(sound);
    }

    /**
     * New words from the model and the time at which it thinks they are heard.
     *
     * @return false if they still belong to an answer that was interrupted or rejected
     */
    public boolean words(String text, long time, long now) {
        oldWords &= now < skipUntil || now - lastWord < WRITING_PAUSE;
        lastWord = now;
        if (oldWords && forbidden) {
            lastForbidden = now;
            return false;
        }
        Word word = new Word(text, time, now, ++newest, !oldWords);
        words.add(word);
        context.add(word);
        return word.wanted();
    }

    /**
     * The words that have to be checked next. New words do not wait until an older check is finished. Every text
     * contains all words that are not approved yet, so a later approval also covers them.
     */
    public Optional<Check> nextCheck() {
        if (newest == requestedUpTo) {
            return Optional.empty();
        }
        requestedUpTo = newest;
        int length = context.stream().mapToInt(word -> word.text().length()).sum();
        while (length > CONTEXT && context.element().number() <= approvedUpTo) {
            length -= context.remove().text().length();
        }
        return Optional.of(new Check(context.stream().map(Word::text).collect(Collectors.joining()), newest));
    }

    public void approve(Check check) {
        approvedUpTo = Math.max(approvedUpTo, check.upTo());
    }

    /** True if these words do not need a check any more: a later one has approved them, or nobody will hear them. */
    public boolean isSettled(Check check) {
        return approvedUpTo >= check.upTo();
    }

    /** True if these words belong to an answer that was already rejected. */
    public boolean isOver(Check check) {
        return overUpTo >= check.upTo();
    }

    /** The answer is not allowed. Nothing more of it is played, no matter how long the model goes on. */
    public void reject(long now, long atLeast) {
        skip(now, now + atLeast);
        oldSound = forbidden = true;
        lastForbidden = words.isEmpty() ? lastForbidden : words.getLast().arrived();
        words.clear();
        context.clear();
        overUpTo = requestedUpTo = approvedUpTo = shownUpTo = newest;
    }

    /** The person has interrupted. Nobody wants to hear the rest of the answer. */
    public void interrupt(long now) {
        skip(now, now);
    }

    /** Nothing is heard until {@link #unmute}, no matter what the model says. */
    public void mute(long now) {
        skip(now, Long.MAX_VALUE);
    }

    /** The next answer is heard again. If the model is still speaking, the rest of that is the old one. */
    public void unmute(long now) {
        skipUntil = Math.min(skipUntil, now);
    }

    private void skip(long now, long until) {
        // A rejection stays one, also if somebody interrupts afterwards.
        skipUntil = forbidden && until != Long.MAX_VALUE ? Math.max(skipUntil == Long.MAX_VALUE ? 0 : skipUntil, until) : until;
        oldWords = true;
        // If the model has been silent for a while, nothing of the old answer is on its way. Its next sound is a new answer.
        oldSound = forbidden || now < skipUntil || silence < NEW_SENTENCE || now - lastWord < WRITING_PAUSE;
        pause = 0;
        sounds.clear();
        beforeSpeech = null;
        words.removeIf(word -> word.number() <= approvedUpTo);
        shownUpTo = newest;
    }

    /**
     * From now on all sound waits at least so long. If the checks are expected to be slow, it is better to begin later
     * than to break off after the first word.
     */
    public void waitFor(long patience) {
        this.patience = patience;
    }

    /** True if there is sound in which somebody speaks. */
    public boolean hasVoice() {
        return sounds.stream().anyMatch(sound -> !sound.silent());
    }

    /** True while the rest of an interrupted or rejected answer is still arriving. */
    public boolean isSkipping() {
        return oldSound;
    }

    /** The answer is complete. The next one is checked without the words of this one. */
    public void answerFinished() {
        context.removeIf(word -> word.number() <= approvedUpTo);
    }

    /** Returns what may be played now. */
    public List<Release> release(long now) {
        List<Release> result = new ArrayList<>();
        while (!sounds.isEmpty()) {
            Sound next = sounds.peek();
            if (now - next.arrived() < patience) {
                break;
            }
            if (next.silent()) {
                sounds.poll();
                pause += next.length();
                // The sentence is over, so its last words are shown even if their time has not quite come. The words of
                // the next sentence wait for its sound.
                String shown = pause >= NEW_SENTENCE ? wordsUntil(endOfVoice + USUAL_DELAY, next.arrived()) : "";
                if (pause <= LONGEST_PAUSE) {
                    result.add(new Release(next.pcm(), shown, false));
                } else {
                    beforeSpeech = next;
                    if (!shown.isEmpty()) {
                        result.add(new Release(new byte[0], shown, false));
                    }
                }
                continue;
            }
            if (waitsForCheck(next)) {
                break;
            }
            if (!hasWords(next)) {
                if (now - next.arrived() < LONGEST_WAIT_WITHOUT_WORDS) {
                    break;
                }
                sounds.poll();
                continue;
            }
            sounds.poll();
            if (beforeSpeech != null) {
                result.add(new Release(beforeSpeech.pcm(), "", false));
                beforeSpeech = null;
            }
            if (pause >= NEW_SENTENCE) {
                setClock(next.place());
            }
            pause = 0;
            endOfVoice = next.place() + next.length();
            longestWait = Math.max(longestWait, now - next.arrived());
            result.add(new Release(next.pcm(), wordsUntil(endOfVoice, next.arrived()), true));
        }
        if (sounds.isEmpty()) {
            // Left over, a word with a wrong time would set the clock of the next answer wrong.
            String overdue = wordsUntil(Long.MIN_VALUE, now);
            if (!overdue.isEmpty()) {
                result.add(new Release(new byte[0], overdue, false));
            }
        }
        words.removeIf(word -> (word.number() <= shownUpTo || !word.wanted()) && word.number() <= approvedUpTo
                && now - word.arrived() > WORDS_BELONG_TO_SOUND);
        return result;
    }

    /** How long the checks have delayed the voice at most, in milliseconds, since the last question. */
    public long takeLongestWait() {
        long result = longestWait;
        longestWait = 0;
        return result;
    }

    private boolean waitsForCheck(Sound sound) {
        return words.stream().anyMatch(word ->
                word.number() > approvedUpTo && word.arrived() + WORDS_ARE_EARLY <= sound.arrived());
    }

    private boolean hasWords(Sound sound) {
        return words.stream().anyMatch(word -> word.wanted() && word.number() <= approvedUpTo && word.arrived() <= sound.arrived()
                && sound.arrived() - word.arrived() <= WORDS_BELONG_TO_SOUND);
    }

    /** The first sound after a pause belongs to the first word that was not heard yet. */
    private void setClock(long place) {
        words.stream().filter(word -> word.wanted() && word.number() > shownUpTo && word.canBeHeard()).findFirst()
                .ifPresent(word -> clock = place - word.time());
    }

    /** @param arrived when the newest sound came that has been played */
    private String wordsUntil(long place, long arrived) {
        StringBuilder text = new StringBuilder();
        for (Word word : words) {
            if (word.number() <= shownUpTo || !word.wanted()) {
                continue;
            }
            // A full stop has no sound of its own. It appears with the word before it.
            boolean heard = word.time() + clock < place || !word.canBeHeard() || arrived - word.arrived() > SOUND_FOLLOWS;
            if (!heard || word.number() > approvedUpTo) {
                break;
            }
            text.append(word.text());
            shownUpTo = word.number();
        }
        return text.toString();
    }

    /** The average loudness of 16 bit sound. */
    public static int loudness(byte[] pcm) {
        long sum = 0;
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            int value = (short) (pcm[i] & 255 | pcm[i + 1] << 8);
            sum += (long) value * value;
        }
        return pcm.length < 2 ? 0 : (int) Math.sqrt(sum / (pcm.length / 2.0));
    }
}
