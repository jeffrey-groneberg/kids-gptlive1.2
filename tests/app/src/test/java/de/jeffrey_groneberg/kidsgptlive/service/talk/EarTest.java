package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class EarTest {
    private final Ear ear = new Ear();
    private long now;

    @Test
    void itNoticesWhenSomebodyStopsSpeaking() {
        speak(3000);
        assertThat(ear.isQuietFor(500, now)).isFalse();

        hear(20, 600);

        assertThat(ear.isQuietFor(500, now)).isTrue();
    }

    @Test
    void itGetsUsedToTheNoiseOfARoom() {
        hear(700, 2_000);
        assertThat(ear.isQuietFor(500, now)).as("only noise").isTrue();

        hear(4000, 400);
        assertThat(ear.isQuietFor(300, now)).as("a voice over the noise").isFalse();
    }

    @Test
    void aLongSentenceDoesNotBecomeNoise() {
        speak(16_000);

        assertThat(ear.isQuietFor(200, now)).isFalse();
        assertThat(ear.voiceLasts(now)).isGreaterThan(10_000);
    }

    @Test
    void aTelevisionInTheBackgroundIsNotThePersonWhoIsSpeaking() {
        speak(2000, 3000);
        speak(2000, 600);

        assertThat(ear.isQuietFor(1500, now)).as("only the television goes on").isTrue();

        speak(40_000, 600);
        assertThat(ear.isQuietFor(500, now)).as("after a while a quiet person counts again").isFalse();
    }

    @Test
    void aShortMhmIsNoLongVoice() {
        hear(60, 1000);
        hear(2500, 360);

        assertThat(ear.voiceLasts(now)).isLessThan(500);

        hear(60, 400);
        assertThat(ear.voiceLasts(now)).isZero();
    }

    /** A voice goes up and down with every syllable, unlike a noise. */
    private void speak(long duration) {
        speak(duration, 3000);
    }

    private void speak(long duration, int loudness) {
        for (long time = 0; time < duration; time += 400) {
            hear(loudness, 320);
            hear(60, 80);
        }
    }

    private void hear(int loudness, long duration) {
        byte[] sound = new byte[1920];
        for (int i = 0; i < sound.length; i += 2) {
            sound[i] = (byte) loudness;
            sound[i + 1] = (byte) (loudness >> 8);
        }
        for (long time = 0; time < duration; time += 40) {
            now += 40;
            ear.hear(sound, now);
        }
    }
}
