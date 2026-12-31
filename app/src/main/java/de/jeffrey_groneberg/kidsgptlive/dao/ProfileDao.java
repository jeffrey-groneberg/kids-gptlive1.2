package de.jeffrey_groneberg.kidsgptlive.dao;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProfileDao extends JpaRepository<Profile, String> {
    List<Profile> findAllByOrderByPositionAscNameAsc();
}
