package de.jeffrey_groneberg.kidsgptlive.dao;

import java.time.Instant;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.ParentNote;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ParentNoteDao extends JpaRepository<ParentNote, Long> {
    @Query("SELECT n FROM ParentNote n JOIN FETCH n.profile ORDER BY n.id DESC")
    List<ParentNote> findNewest(Limit limit);

    void deleteByCreatedAtBefore(Instant time);
}
