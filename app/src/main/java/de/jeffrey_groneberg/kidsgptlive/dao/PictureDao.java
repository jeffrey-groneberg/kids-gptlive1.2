package de.jeffrey_groneberg.kidsgptlive.dao;

import java.util.List;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.Picture;
import de.jeffrey_groneberg.kidsgptlive.model.PictureKind;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PictureDao extends JpaRepository<Picture, String> {
    List<Picture> findByTalkProfileIdAndKindOrderByCreatedAtDesc(String profileId, PictureKind kind, Limit limit);

    @Query("SELECT p FROM Picture p JOIN FETCH p.talk t JOIN FETCH t.profile WHERE p.id = :id")
    Optional<Picture> findWithProfile(String id);
}
