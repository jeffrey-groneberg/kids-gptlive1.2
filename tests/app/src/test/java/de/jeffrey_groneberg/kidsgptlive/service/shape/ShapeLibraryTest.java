package de.jeffrey_groneberg.kidsgptlive.service.shape;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Optional;

import javax.imageio.ImageIO;

import de.jeffrey_groneberg.kidsgptlive.dao.LearnedShapeDao;
import de.jeffrey_groneberg.kidsgptlive.model.shape.KnownShape;
import de.jeffrey_groneberg.kidsgptlive.model.shape.LearnedShape;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ShapeLibraryTest {
    private final LearnedShapeDao learned = mock(LearnedShapeDao.class);

    @Test
    void whatWasSculptedOnceIsThereTheNextTime() throws IOException {
        KnownShape platypus = new KnownShape("platypus", "a platypus");
        when(learned.findKnown()).thenReturn(List.of(platypus));
        when(learned.findById("platypus")).thenReturn(Optional.of(new LearnedShape("platypus", "a platypus", new byte[] {1, 2, 3})));

        ShapeLibrary afterARestart = new ShapeLibrary(JsonMapper.shared(), learned);

        assertThat(afterARestart.byId("platypus")).contains(platypus);
        assertThat(afterARestart.picture("platypus")).containsExactly(1, 2, 3);
        assertThat(afterARestart.byId("elephant")).as("comes with the app").isPresent();
    }

    /** For everybody who adds a shape, see the page "Add shapes to the library" in the guide. */
    @Test
    void everyShapeOfTheAppIsComplete() throws IOException {
        ShapeLibrary library = new ShapeLibrary(JsonMapper.shared(), learned);

        assertThat(library.unpainted()).extracting(KnownShape::id).as("shapes without a picture").isEmpty();
        for (KnownShape shape : library.builtIn()) {
            assertThat(shape.id()).matches("[a-z0-9]+(-[a-z0-9]+)*");
            assertThat(shape.look()).as("look of " + shape.id()).isNotBlank();
            assertThat(shape.seen()).as("seen of " + shape.id()).isNotBlank();
            shape.points().forEach((name, at) -> assertThat(at).as(name + " of " + shape.id()).hasSize(2).allMatch(value -> Math.abs(value) <= 1));
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(library.picture(shape.id())));
            assertThat(picture.getRGB(0, 0) >>> 24).as(shape.id() + " has a transparent background").isZero();
        }
    }
}
