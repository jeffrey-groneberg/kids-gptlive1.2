package de.jeffrey_groneberg.kidsgptlive.service;

import java.time.Duration;

import de.jeffrey_groneberg.kidsgptlive.model.DisplayMoment;

/** A talk that is happening right now. All methods return at once. */
public interface LiveTalk {
    /** Sound from the microphone: 24 kHz, 16 bit, mono. */
    void hear(byte[] sound);

    /** Somebody holds something in front of the camera. */
    void look(byte[] photo);

    /** Somebody has touched the assistant while it was speaking: it stops at once. */
    void hush();

    void end();

    /** @param time since the person has stopped speaking */
    void displayNoticed(DisplayMoment moment, Duration time);

    /** How well the display could keep up, see {@code DisplayMessage}. */
    void displayReports(int holes, int cushion, int framesPerSecond, int quality);
}
