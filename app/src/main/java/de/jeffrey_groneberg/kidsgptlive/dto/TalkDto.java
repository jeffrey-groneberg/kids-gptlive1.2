package de.jeffrey_groneberg.kidsgptlive.dto;

import java.time.Instant;

import de.jeffrey_groneberg.kidsgptlive.model.Talk;

/** A talk in the list. */
public record TalkDto(String id, String title, String shapeId, Instant updatedAt) {
    public static TalkDto of(Talk talk) {
        return new TalkDto(talk.getId(), talk.getTitle(), talk.getShapeId(), talk.getUpdatedAt());
    }
}
