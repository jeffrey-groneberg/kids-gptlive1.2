package de.jeffrey_groneberg.kidsgptlive.dao;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TalkDao extends JpaRepository<Talk, String> {
    @Query("SELECT t FROM Talk t JOIN FETCH t.profile WHERE t.id = :id")
    Optional<Talk> findWithProfile(String id);

    /** The talks of a person, newest first. Talks in which nothing was said do not count. */
    @Query("""
            SELECT t FROM Talk t WHERE t.profile.id = :profileId
            AND EXISTS (SELECT m FROM Message m WHERE m.talk = t)
            ORDER BY t.updatedAt DESC""")
    List<Talk> findSpokenTalks(String profileId, Limit limit);

    List<Talk> findByUpdatedAtBefore(Instant time);

    @Query("SELECT t FROM Talk t WHERE t.updatedAt < :time AND NOT EXISTS (SELECT m FROM Message m WHERE m.talk = t)")
    List<Talk> findEmptyTalksBefore(Instant time);
}
