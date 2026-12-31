package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ClearWordsTest {
    @ParameterizedTest
    @ValueSource(strings = {" Stopp", "Stopp, stopp, stopp.", "Hör auf", "Aha, sei mal leise!", "Please stop!", "Be quiet."})
    void theseEndAnAnswerAtOnce(String words) {
        assertThat(ClearWords.stop(words)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Hör nicht auf!", "Don’t stop", "Bitte nicht stopp", "Stopp, ich will lieber einen Dino", "Ein Stoppschild", ""})
    void theseHaveToBeRead(String words) {
        assertThat(ClearWords.stop(words)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {" Mhm", "Hmm.", "Aha!", "Oh, wow", "Mm mm", "Haha"})
    void whoeverSaysThisOnlyListens(String words) {
        assertThat(ClearWords.onlyListen(words)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Hm?", "Mhm, aber warum?", "Mama", "Ja", "Stopp", "", " "})
    void thisIsMoreThanListening(String words) {
        assertThat(ClearWords.onlyListen(words)).isFalse();
    }

    @Test
    void aVeryLongMmmDoesNotStopTheTalk() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertThat(ClearWords.onlyListen("M".repeat(5000) + " lecker")).isFalse());
    }

    @ParameterizedTest
    @ValueSource(strings = {" Can you show me how ", "I want a", "Because my", "Zeig mir mal, wie", "Ich will einen", "Ein Hund und", "Ähm",
            "What is heavier", " What is heavier  A car ", "Mhm. Was ist größer", "What is heavier ? A car.", "What is heavier, a car or an"})
    void whoeverPausesHereIsThinking(String words) {
        assertThat(ClearWords.areHalfASentence(words)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"What is heavier?", "What is heavier, a car or an elephant", "My brother is bigger, what now", "And how", "Und wie?",
            "Can you show me how?", "Hör auf", "Was ist das", "Mach das zu.", "", " "})
    void thisCanBeTheEnd(String words) {
        assertThat(ClearWords.areHalfASentence(words)).isFalse();
    }
}
