package de.jeffrey_groneberg.kidsgptlive.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

/** A picture that belongs to a talk. Its file is in {@link PictureFile}. */
@Entity
public class Picture {
    @Id
    private String id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Talk talk;
    @Enumerated(EnumType.STRING)
    private PictureKind kind;
    private String title;
    private Instant createdAt;

    protected Picture() {
        // for JPA
    }

    public Picture(Talk talk, PictureKind kind, String title, Instant now) {
        this.id = UUID.randomUUID().toString();
        this.talk = talk;
        this.kind = kind;
        this.title = title;
        this.createdAt = now;
    }

    public String getId() {
        return id;
    }

    public Talk getTalk() {
        return talk;
    }

    public PictureKind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
