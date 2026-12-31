package de.jeffrey_groneberg.kidsgptlive.service.impl;

import de.jeffrey_groneberg.kidsgptlive.dao.SettingDao;
import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;
import de.jeffrey_groneberg.kidsgptlive.model.Setting;
import de.jeffrey_groneberg.kidsgptlive.service.SettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Keeps the settings as one JSON document. */
@Service
@Transactional
class SettingsServiceImpl implements SettingsService {
    private static final String NAME = "family";

    private final SettingDao settings;
    private final JsonMapper json;

    SettingsServiceImpl(SettingDao settings, JsonMapper json) {
        this.settings = settings;
        this.json = json;
    }

    @Override
    @Transactional(readOnly = true)
    public FamilySettings current() {
        return settings.findById(NAME)
                .map(setting -> json.readValue(setting.getValue(), FamilySettings.class))
                .orElse(FamilySettings.DEFAULT);
    }

    @Override
    public void change(FamilySettings changed) {
        settings.save(new Setting(NAME, json.writeValueAsString(changed)));
    }
}
