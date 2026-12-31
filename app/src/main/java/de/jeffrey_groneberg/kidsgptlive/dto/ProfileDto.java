package de.jeffrey_groneberg.kidsgptlive.dto;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.ScreenColor;

public record ProfileDto(String id, String name, ScreenColor color, AgeGroup ageGroup, boolean needsPin) {
    public static ProfileDto of(Profile profile, Language language) {
        return new ProfileDto(profile.getId(), profile.nameIn(language), profile.getColor(), profile.getAgeGroup(),
                !profile.getAgeGroup().child());
    }
}
