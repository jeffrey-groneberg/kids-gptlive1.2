package de.jeffrey_groneberg.kidsgptlive.dto;

import de.jeffrey_groneberg.kidsgptlive.model.Language;

import java.util.List;

/** What the app needs to know when it starts. */
public record FamilyDto(Language language, String assistantName, List<ProfileDto> profiles, boolean pinChosen, boolean parentAreaOpen) {
}
