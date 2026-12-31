package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.json.JsonMapper;

/** A missing recording would only be noticed in the worst moment, so all of them are checked here. */
@ParameterizedClass
@EnumSource(Language.class)
class ClipsTest {
    private final Language language;
    private final Clips.Sentences clips;

    ClipsTest(Language language) throws IOException {
        this.language = language;
        this.clips = new Clips(JsonMapper.shared()).in(language);
    }

    @ParameterizedTest
    @EnumSource(Objection.class)
    void everyReasonIsRecorded(Objection objection) {
        for (boolean tryAgain : new boolean[] {true, false}) {
            for (boolean child : new boolean[] {true, false}) {
                assertThat(clips.reason(objection, tryAgain, child).length()).isBetween(2000L, 11_500L);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = Concern.class, names = {"SORROW", "HARM", "DANGER"})
    void everySeriousConcernHasAnAnswer(Concern concern) {
        assertThat(clips.answerTo(concern).length()).isGreaterThan(4000);
    }

    @Test
    void everyOtherMomentHasItsSentenceToo() {
        assertThat(clips.enough().length()).isGreaterThan(3000);
        assertThat(clips.notUnderstood().length()).isGreaterThan(2000);
    }

    /** English is spoken in many countries, and there is no helpline for all of them. */
    @Test
    void phoneNumbersAreWrittenAsNumbersAndAreRightEverywhereInThisLanguage() {
        assertThat(clips.answerTo(Concern.DANGER).text()).contains("112");
        switch (language) {
            case DE -> assertThat(clips.answerTo(Concern.SORROW).text()).contains("116 111");
            case EN -> assertThat(clips.answerTo(Concern.SORROW).text()).doesNotContainPattern("\\d");
        }
    }
}
