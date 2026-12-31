package de.jeffrey_groneberg.kidsgptlive.service;

import java.util.Optional;

/** Photos from the web that were found and checked during a talk. They are forgotten after a while. */
public interface FoundPhotoService {
    Optional<byte[]> file(String id);
}
