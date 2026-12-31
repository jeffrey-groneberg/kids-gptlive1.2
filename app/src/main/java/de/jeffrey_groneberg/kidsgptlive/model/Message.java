package de.jeffrey_groneberg.kidsgptlive.model;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

/** What somebody said in a talk, or a picture that appeared in it. */
@Entity
public class Message {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Talk talk;
    @Enumerated(EnumType.STRING)
    private Speaker speaker;
    private String text;
    @ManyToOne(fetch = FetchType.LAZY)
    private Picture picture;
    private Instant createdAt;

    protected Message() {
        // for JPA
    }

    public Message(Talk talk, Speaker speaker, String text, Picture picture, Instant now) {
        this.talk = talk;
        this.speaker = speaker;
        this.text = text;
        this.picture = picture;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Talk getTalk() {
        return talk;
    }

    public Speaker getSpeaker() {
        return speaker;
    }

    public String getText() {
        return text;
    }

    public Picture getPicture() {
        return picture;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
