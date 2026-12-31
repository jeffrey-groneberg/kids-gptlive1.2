package de.jeffrey_groneberg.kidsgptlive.dao;

import de.jeffrey_groneberg.kidsgptlive.model.Setting;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettingDao extends JpaRepository<Setting, String> {
}
