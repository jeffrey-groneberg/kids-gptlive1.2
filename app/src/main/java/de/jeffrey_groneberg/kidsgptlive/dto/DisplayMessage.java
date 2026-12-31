package de.jeffrey_groneberg.kidsgptlive.dto;

import de.jeffrey_groneberg.kidsgptlive.model.DisplayMoment;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/** What the display tells the server during a talk. Sound is sent separately, as binary data. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = DisplayMessage.Hush.class, name = "hush"),
        @JsonSubTypes.Type(value = DisplayMessage.Moment.class, name = "moment"),
        @JsonSubTypes.Type(value = DisplayMessage.Report.class, name = "report")})
public sealed interface DisplayMessage {
    /** Somebody has touched the assistant while it was speaking. */
    record Hush() implements DisplayMessage {
    }

    /**
     * The person has got an answer.
     *
     * @param after milliseconds since the person has stopped speaking
     */
    record Moment(DisplayMoment what, int after) implements DisplayMessage {
    }

    /**
     * How well the display could keep up during the talk.
     *
     * @param holes           how often the voice broke off because sound was late
     * @param cushion         how much sound the display collects before it starts to play, in milliseconds
     * @param framesPerSecond how smoothly the avatar moved
     * @param quality         the level of detail of the avatar, from 0 to 3
     */
    record Report(int holes, int cushion, int framesPerSecond, int quality) implements DisplayMessage {
    }
}
