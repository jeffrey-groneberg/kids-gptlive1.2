package de.jeffrey_groneberg.kidsgptlive.dto;

import java.time.Instant;

import de.jeffrey_groneberg.kidsgptlive.model.Message;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;

public record MessageDto(Speaker speaker, String text, String pictureId, Instant createdAt) {
    public static MessageDto of(Message message) {
        return new MessageDto(message.getSpeaker(), message.getText(),
                message.getPicture() == null ? null : message.getPicture().getId(), message.getCreatedAt());
    }
}
