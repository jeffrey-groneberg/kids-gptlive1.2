package de.jeffrey_groneberg.kidsgptlive.service;

import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;

/** What the parents have decided. */
public interface SettingsService {
    FamilySettings current();

    void change(FamilySettings settings);
}
