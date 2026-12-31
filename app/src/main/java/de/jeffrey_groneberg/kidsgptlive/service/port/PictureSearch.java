package de.jeffrey_groneberg.kidsgptlive.service.port;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.Language;

/** Finds real photos of something. */
public interface PictureSearch {
    /**
     * A photo that was found but not checked yet.
     *
     * @param file  where the photo is
     * @param page  the page that explains it. People can open it.
     * @param title the title of that page
     * @param site  the name of the website
     */
    record Photo(String file, String page, String title, String site) {
    }

    /**
     * The best photos first. Empty if there are none.
     *
     * @param topic a noun in this language, for example "hedgehog"
     * @throws ModelException when the search does not work
     */
    List<Photo> search(String topic, Language language);

    /** @throws ModelException when the photo cannot be loaded */
    byte[] load(Photo photo);
}
