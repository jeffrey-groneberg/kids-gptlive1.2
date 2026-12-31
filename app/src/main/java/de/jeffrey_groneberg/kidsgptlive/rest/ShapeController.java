package de.jeffrey_groneberg.kidsgptlive.rest;

import java.time.Duration;

import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import de.jeffrey_groneberg.kidsgptlive.service.ShapeService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The shapes of the avatar. */
@RestController
class ShapeController {
    private final ShapeService shapes;

    ShapeController(ShapeService shapes) {
        this.shapes = shapes;
    }

    /** The layers for the graphics chip. */
    @GetMapping("/api/shapes/{address}")
    ResponseEntity<byte[]> layers(@PathVariable String address) {
        return file(shapes.layers(address).orElseThrow(ShapeController::missing), MediaType.APPLICATION_OCTET_STREAM);
    }

    /** A small picture of the shape for lists. */
    @GetMapping("/api/shapes/{id}/picture")
    ResponseEntity<byte[]> picture(@PathVariable String id) {
        return file(shapes.picture(id).orElseThrow(ShapeController::missing), MediaType.IMAGE_PNG);
    }

    private static ResponseEntity<byte[]> file(byte[] content, MediaType type) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(12))).contentType(type).body(content);
    }

    private static NotFoundException missing() {
        return new NotFoundException(Text.SHAPE_IS_GONE);
    }
}
