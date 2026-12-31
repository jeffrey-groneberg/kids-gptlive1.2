package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * A tool for developers, not part of the running app: paints the shapes from {@code shapes.json} that have no
 * picture yet. The guide shows how to use it on the page "Add shapes to the library".
 */
@Component
@Profile("paint-shapes")
class LibraryPainter implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(LibraryPainter.class);
    private static final Path FOLDER = Path.of("src/main/resources/shapes");

    private final ShapeLibrary library;
    private final Sculptor sculptor;

    LibraryPainter(ShapeLibrary library, Sculptor sculptor) {
        this.library = library;
        this.sculptor = sculptor;
    }

    @Override
    public void run(ApplicationArguments arguments) throws Exception {
        // One after the other: a picture takes about 15 seconds, and the template allows 4 in a minute.
        library.unpainted().forEach(this::paint);
        log.info("The painter is finished");
        System.exit(0);
    }

    private void paint(KnownShape entry) {
        try {
            Files.write(FOLDER.resolve(entry.id() + ".png"), sculptor.sculpt(entry.look()));
            log.info("{} is painted", entry.id());
        } catch (IOException | ModelException e) {
            log.warn("{} is still missing: {}", entry.id(), e.getMessage());
        }
    }
}
