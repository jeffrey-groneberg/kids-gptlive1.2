package de.jeffrey_groneberg.kidsgptlive.model.shape;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** A sculpture that was made for this family, see {@link KnownShape} for its id and look. */
@Entity
public class LearnedShape {
    @Id
    private String id;
    private String look;
    /** PNG with a transparent background. */
    private byte[] picture;

    protected LearnedShape() {
        // for JPA
    }

    public LearnedShape(String id, String look, byte[] picture) {
        this.id = id;
        this.look = look;
        this.picture = picture;
    }

    public byte[] getPicture() {
        return picture;
    }
}
