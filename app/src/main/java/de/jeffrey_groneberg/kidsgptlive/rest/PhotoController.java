package de.jeffrey_groneberg.kidsgptlive.rest;

import java.io.IOException;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalk;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService;
import de.jeffrey_groneberg.kidsgptlive.service.NotFoundException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Photos for a running talk. They come from the camera of the display or from a phone. The token belongs to one talk
 * and is worthless as soon as the talk is over.
 */
@RestController
class PhotoController {
    private final LiveTalkService talks;

    PhotoController(LiveTalkService talks) {
        this.talks = talks;
    }

    @PostMapping("/api/photos/{token}")
    void show(@PathVariable String token, @RequestParam MultipartFile photo) throws IOException {
        talk(token).look(photo.getBytes());
    }

    /** A phone asks whether the talk is still running before it opens the camera. */
    @GetMapping("/api/photos/{token}")
    void check(@PathVariable String token) {
        talk(token);
    }

    /** The QR code that opens the camera page on a phone. */
    @GetMapping("/api/photos/{token}/qr")
    ResponseEntity<String> qrCode(@PathVariable String token) throws WriterException {
        talk(token);
        String address = ServletUriComponentsBuilder.fromCurrentContextPath().queryParam("foto", token).toUriString();
        BitMatrix code = new QRCodeWriter().encode(address, BarcodeFormat.QR_CODE, 0, 0);
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < code.getHeight(); y++) {
            for (int x = 0; x < code.getWidth(); x++) {
                if (code.get(x, y)) {
                    path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
        }
        return ResponseEntity.ok().contentType(MediaType.valueOf("image/svg+xml")).body("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 %d %d" shape-rendering="crispEdges">\
                <path fill="#fff" d="M0 0h%dv%dH0z"/><path d="%s"/></svg>""".formatted(
                code.getWidth(), code.getHeight(), code.getWidth(), code.getHeight(), path));
    }

    private LiveTalk talk(String token) {
        return talks.byPhotoToken(token).orElseThrow(() ->
                new NotFoundException(Text.TALK_IS_OVER));
    }
}
