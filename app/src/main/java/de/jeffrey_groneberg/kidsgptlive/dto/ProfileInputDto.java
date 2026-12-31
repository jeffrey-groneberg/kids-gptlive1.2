package de.jeffrey_groneberg.kidsgptlive.dto;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.ScreenColor;

/** What the parents enter for a person. */
public record ProfileInputDto(String name, ScreenColor color, AgeGroup ageGroup) {
}
