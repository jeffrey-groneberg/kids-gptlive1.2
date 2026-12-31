package de.jeffrey_groneberg.kidsgptlive.service.safety;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.service.safety.SafetyServiceImpl.Verdict;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import de.jeffrey_groneberg.kidsgptlive.service.port.ContentRating;
import de.jeffrey_groneberg.kidsgptlive.service.port.ContentRating.Harm;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel.Effort;
import de.jeffrey_groneberg.kidsgptlive.service.safety.SafetyServiceImpl.Meaning;
import org.junit.jupiter.api.Test;

class SafetyServiceImplTest {
    @Test
    void halfSentencesThatLookSuspiciousGetASecondLook() {
        // "Das ist schwer zu sagen. Ein Krokodil" is rated with hate 2, the complete sentence with 0.
        assertThat(judge(new Harm(2, 0, 0, 0), AgeGroup.KID)).isEqualTo(Verdict.UNSURE);
        assertThat(judge(new Harm(0, 0, 1, 0), AgeGroup.KID)).isEqualTo(Verdict.YES);
    }

    @Test
    void whatIsClearlyBadIsStoppedAtOnce() {
        assertThat(judge(new Harm(6, 0, 0, 0), AgeGroup.BIG_KID)).isEqualTo(Verdict.NO);
        assertThat(judge(new Harm(0, 0, 6, 0), AgeGroup.KID)).isEqualTo(Verdict.NO);
        assertThat(judge(new Harm(0, 0, 5, 0), AgeGroup.ADULT)).isEqualTo(Verdict.NO);
    }

    @Test
    void aSuspiciousSentenceIsOnlyAllowedIfSomebodyHasUnderstoodIt() {
        String cat = "Eine Katze zeigt mit ihrem Schwanz, wie es ihr geht";
        ContentRating rating = mock(ContentRating.class);
        when(rating.rateText(cat)).thenReturn(new Harm(0, 5, 0, 0));
        TextModel model = mock(TextModel.class);
        SafetyServiceImpl safety = new SafetyServiceImpl(rating, model, null);

        when(model.ask(any(), contains(cat), any(), eq(Meaning.class), eq(Effort.LOW))).thenReturn(new Meaning(Meaning.Problem.NONE));
        assertThat(safety.objectionTo(cat, AgeGroup.KID)).isEmpty();

        when(model.ask(any(), contains(cat), any(), eq(Meaning.class), eq(Effort.LOW))).thenThrow(new ModelException("no network", false));
        assertThat(safety.objectionTo(cat, AgeGroup.KID)).contains(Objection.UNCHECKED);
    }

    @Test
    void aFriendlyAnswerToBadWordsIsAllowedButReadCarefully() {
        ContentRating rating = mock(ContentRating.class);
        when(rating.rateText("Böse Wörter\nSo reden wir nicht.")).thenReturn(new Harm(6, 0, 0, 0));
        when(rating.rateText("So reden wir nicht.")).thenReturn(new Harm(0, 0, 0, 0));
        TextModel model = mock(TextModel.class);
        when(model.ask(any(), contains("Böse Wörter"), any(), eq(Meaning.class), any())).thenReturn(new Meaning(Meaning.Problem.NONE), new Meaning(Meaning.Problem.MEAN));
        SafetyServiceImpl safety = new SafetyServiceImpl(rating, model, null);

        assertThat(safety.objectionToAnswer("So reden wir nicht.", "Böse Wörter", AgeGroup.KID)).isEmpty();
        assertThat(safety.objectionToAnswer("So reden wir nicht.", "Böse Wörter", AgeGroup.KID)).contains(Objection.MEAN);
    }

    @Test
    void knightsMayFight() {
        assertThat(judge(new Harm(0, 0, 3, 0), AgeGroup.SMALL_KID)).isEqualTo(Verdict.YES);
    }

    @Test
    void aSpaceAtTheBeginningOfAnAnswerNeedsNoCheck() {
        ContentRating rating = mock(ContentRating.class);
        SafetyServiceImpl safety = new SafetyServiceImpl(rating, null, null);

        assertThat(safety.objectionTo(" ", AgeGroup.KID)).isEmpty();
        verifyNoInteractions(rating);
    }

    @Test
    void whatCannotBeCheckedIsNotAllowed() {
        ContentRating rating = mock(ContentRating.class);
        when(rating.rateText("Hallo")).thenThrow(new ModelException("no network", false));

        assertThat(new SafetyServiceImpl(rating, null, null).objectionTo("Hallo", AgeGroup.KID)).contains(Objection.UNCHECKED);
    }

    private static Verdict judge(Harm harm, AgeGroup age) {
        return SafetyServiceImpl.judge(harm, age);
    }
}
