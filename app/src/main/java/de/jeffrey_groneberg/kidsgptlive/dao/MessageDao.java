package de.jeffrey_groneberg.kidsgptlive.dao;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.Message;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageDao extends JpaRepository<Message, Long> {
    List<Message> findByTalkIdOrderByCreatedAtAscIdAsc(String talkId);
}
