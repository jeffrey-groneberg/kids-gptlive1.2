package de.jeffrey_groneberg.kidsgptlive.dao;

import de.jeffrey_groneberg.kidsgptlive.model.PictureFile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PictureFileDao extends JpaRepository<PictureFile, String> {
}
