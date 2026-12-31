package de.jeffrey_groneberg.kidsgptlive.dao;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.LearnedShape;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LearnedShapeDao extends JpaRepository<LearnedShape, String> {
    /** All of them, without their pictures. */
    @Query("SELECT new de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape(s.id, s.look) FROM LearnedShape s ORDER BY s.id")
    List<KnownShape> findKnown();
}
