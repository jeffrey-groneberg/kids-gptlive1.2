package de.jeffrey_groneberg.kidsgptlive.rest;

import java.time.Duration;

import de.jeffrey_groneberg.kidsgptlive.model.Picture;
import de.jeffrey_groneberg.kidsgptlive.service.FoundPhotoService;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The picture files. */
@RestController
class PictureController {
    private final HistoryService history;
    private final FoundPhotoService photos;
    private final ParentDoor door;

    PictureController(HistoryService history, FoundPhotoService photos, ParentDoor door) {
        this.photos = photos;
        this.history = history;
        this.door = door;
    }

    /** A photo from the web, as long as the talk remembers it. Nobody can guess its address. */
    @GetMapping("/api/found/{id}")
    ResponseEntity<byte[]> found(@PathVariable String id) {
        return photos.file(id).map(file -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).body(file))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/pictures/{id}")
    ResponseEntity<byte[]> picture(@PathVariable String id, HttpServletRequest request) {
        Picture picture = history.picture(id);
        door.mayUse(picture.getTalk().getProfile(), request);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .contentType(MediaType.IMAGE_JPEG)
                .body(history.pictureFile(id));
    }
}
