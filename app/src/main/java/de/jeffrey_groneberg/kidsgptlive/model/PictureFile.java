package de.jeffrey_groneberg.kidsgptlive.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** The file of a {@link Picture}. The database deletes it together with the picture. */
@Entity
public class PictureFile {
    @Id
    private String pictureId;
    private byte[] content;

    protected PictureFile() {
        // for JPA
    }

    public PictureFile(String pictureId, byte[] content) {
        this.pictureId = pictureId;
        this.content = content;
    }

    public byte[] getContent() {
        return content;
    }
}
