package de.jeffrey_groneberg.kidsgptlive.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import org.hibernate.annotations.DynamicUpdate;

/**
 * One talk, from the tap on the avatar until it says goodbye. It can be continued later.
 *
 * <p>Only what has changed is written: while somebody still talks, the title is written at the same time as {@code updatedAt}.
 */
@Entity
@DynamicUpdate
public class Talk {
    @Id
    private String id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Profile profile;
    private String title;
    /** What it was about, in a few sentences. The assistant reads this when the talk continues. */
    private String summary;
    /** The shape that stands for this talk in the list, or null. */
    private String shapeId;
    private Instant createdAt;
    private Instant updatedAt;

    protected Talk() {
        // for JPA
    }

    /** @param title for the time until it is over and a model has found a better one */
    public Talk(Profile profile, String title, Instant now) {
        this.id = UUID.randomUUID().toString();
        this.profile = profile;
        this.title = title;
        this.summary = "";
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void describe(String newTitle, String newSummary, String newShapeId) {
        this.title = newTitle;
        this.summary = newSummary;
        this.shapeId = newShapeId;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public String getId() {
        return id;
    }

    public Profile getProfile() {
        return profile;
    }

    public String getTitle() {
        return title;
    }

    public String getSummary() {
        return summary;
    }

    public String getShapeId() {
        return shapeId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
