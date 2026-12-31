package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class UnheardTest {
    private final Unheard unheard = new Unheard();
    private long now = 1000;
    private int told;

    private void pass(long milliseconds, boolean speaks, boolean busy) {
        for (long time = 0; time < milliseconds; time += 50, now += 50) {
            told += unheard.shouldBeTold(speaks ? time : 0, busy, now) ? 1 : 0;
        }
    }

    @Test
    void whoIsNotUnderstoodTwiceIsToldOnce() {
        pass(1500, true, false);
        pass(4000, false, false);
        assertThat(told).isZero();
        pass(1500, true, false);
        pass(4000, false, false);
        assertThat(told).isEqualTo(1);
        for (int i = 0; i < 5; i++) {
            pass(1500, true, false);
            pass(4000, false, false);
        }
        assertThat(told).as("a television is told only once").isEqualTo(1);
    }

    @Test
    void whoIsUnderstoodOrOnlyCoughsOrSpeaksIntoAnAnswerIsLeftAlone() {
        for (int i = 0; i < 4; i++) {
            pass(1500, true, false);
            pass(1000, false, false);
            unheard.understood();
            pass(4000, false, false);
            pass(400, true, false);
            pass(4000, false, false);
            pass(1500, true, true);
            pass(4000, false, false);
        }
        assertThat(told).isZero();
    }
}
