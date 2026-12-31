package de.jeffrey_groneberg.kidsgptlive.service;

import java.time.ZoneId;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;

/** Starts talks and finds running ones. */
public interface LiveTalkService {
    /**
     * Who wants to talk, and what their display knows.
     *
     * @param talkId   the talk to continue, or null for a new one
     * @param stage    how much room the display has
     * @param language what they hear and read
     * @param zone     where they are, for the time and the weather
     */
    record Visitor(String profileId, String talkId, StageSize stage, Language language, ZoneId zone) {
    }

    /**
     * Starts a new talk or continues an old one.
     *
     * @return empty if the daily limit is used up. The screen has already been told
     */
    Optional<LiveTalk> begin(Visitor visitor, TalkScreen screen);

    /** The running talk that handed out this token to a phone. */
    Optional<LiveTalk> byPhotoToken(String token);
}
