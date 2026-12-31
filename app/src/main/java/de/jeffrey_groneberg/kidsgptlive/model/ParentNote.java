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

/** Something the parents should know. */
@Entity
public class ParentNote {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Profile profile;
    @Enumerated(EnumType.STRING)
    private Concern concern;
    private String detail;
    private Instant createdAt;

    protected ParentNote() {
        // for JPA
    }

    public ParentNote(Profile profile, Concern concern, String detail, Instant now) {
        this.profile = profile;
        this.concern = concern;
        this.detail = detail;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Profile getProfile() {
        return profile;
    }

    public Concern getConcern() {
        return concern;
    }

    public String getDetail() {
        return detail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
