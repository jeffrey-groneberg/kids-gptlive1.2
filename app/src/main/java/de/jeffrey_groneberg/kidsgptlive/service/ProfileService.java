package de.jeffrey_groneberg.kidsgptlive.service;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.ScreenColor;

/** The members of the family. */
public interface ProfileService {
    List<Profile> all();

    /** @throws NotFoundException when there is no such person */
    Profile get(String id);

    Profile add(String name, ScreenColor color, AgeGroup ageGroup);

    Profile change(String id, String name, ScreenColor color, AgeGroup ageGroup);

    /** Removes a person with all talks and pictures. */
    void remove(String id);
}
