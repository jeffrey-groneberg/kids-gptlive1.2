package de.jeffrey_groneberg.kidsgptlive.dto;

import java.time.Instant;

import de.jeffrey_groneberg.kidsgptlive.model.Picture;

public record PictureDto(String id, String title, String talkId, Instant createdAt) {
    public static PictureDto of(Picture picture) {
        return new PictureDto(picture.getId(), picture.getTitle(), picture.getTalk().getId(), picture.getCreatedAt());
    }
}
