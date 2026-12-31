package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.Arrays;

import de.jeffrey_groneberg.kidsgptlive.service.safety.SpeechGate;

/**
 * Notices whether somebody is speaking at the moment, only by how loud it is. A voice goes up and down all the time, and
 * between two syllables only the noise of the room is left. So the quietest moment of the last second is the noise, no
 * matter whether it is a fan, the rain or a vacuum cleaner. A television also has a voice, but it is much quieter than
 * the person who is speaking with the assistant.
 */
final class Ear {
    private static final int SURELY_QUIET = 150;
    private static final double LOUDER_THAN_THE_ROOM = 2;
    private static final double FAR_AWAY = 0.33;
    /** After so many milliseconds somebody else can be half as loud and still count. */
    private static final double FORGETS_IN = 8000;
    /** The last 1.2 seconds in pieces of 40 ms. */
    private static final int REMEMBERED = 30;
    /** Pauses between words belong to the same voice. */
    private static final long SAME_VOICE = 350;

    private final int[] loudness = new int[REMEMBERED];
    private int position;
    private double nearVoice;
    private long lastSound;
    private long lastVoice;
    private long voiceSince;

    void hear(byte[] sound, long now) {
        int loud = SpeechGate.loudness(sound);
        loudness[position++ % REMEMBERED] = loud;
        int noise = Arrays.stream(loudness).min().orElse(0);
        nearVoice *= Math.pow(0.5, Math.min(FORGETS_IN, now - lastSound) / FORGETS_IN);
        lastSound = now;
        if (loud > Math.max(Math.max(SURELY_QUIET, noise * LOUDER_THAN_THE_ROOM), nearVoice * FAR_AWAY)) {
            nearVoice = Math.max(nearVoice, loud);
            if (now - lastVoice > SAME_VOICE) {
                voiceSince = now;
            }
            lastVoice = now;
        }
    }

    boolean isQuietFor(long duration, long now) {
        return now - lastVoice >= duration;
    }

    /** When somebody was heard for the last time. */
    long lastVoice() {
        return lastVoice;
    }

    /** How long somebody has been speaking without a longer pause. 0 if nobody speaks. */
    long voiceLasts(long now) {
        return now - lastVoice > SAME_VOICE ? 0 : lastVoice - voiceSince;
    }
}
