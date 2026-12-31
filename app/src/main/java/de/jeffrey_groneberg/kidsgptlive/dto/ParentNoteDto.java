package de.jeffrey_groneberg.kidsgptlive.dto;

import java.time.Instant;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.ParentNote;

public record ParentNoteDto(String profileName, Concern concern, String detail, Instant createdAt) {
    public static ParentNoteDto of(ParentNote note, Language language) {
        return new ParentNoteDto(note.getProfile().nameIn(language), note.getConcern(), note.getDetail(), note.getCreatedAt());
    }
}
