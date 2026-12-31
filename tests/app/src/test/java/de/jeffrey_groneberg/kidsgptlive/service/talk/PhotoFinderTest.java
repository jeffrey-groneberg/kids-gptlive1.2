package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import javax.imageio.ImageIO;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Link;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import de.jeffrey_groneberg.kidsgptlive.service.SafetyService;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.PictureSearch;
import de.jeffrey_groneberg.kidsgptlive.service.port.PictureSearch.Photo;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PhotoFinderTest {
    private static final Photo FIRST = new Photo("https://a/1.jpg", "https://a/igel", "Igel", "Klexikon");
    private static final Photo SECOND = new Photo("https://a/2.jpg", "https://a/igel", "Igel", "Klexikon");

    private final PictureSearch search = mock();
    private final SafetyService safety = mock();
    private String look = "{\"shows\":\"ein Igel im Laub\",\"fits\":9,\"suitable\":true}";
    private final Queue<String> looks = new ConcurrentLinkedQueue<>();
    private final TextModel model = new TextModel() {
        @Override
        public <T> T ask(String instructions, String input, Map<String, Object> schema, Class<T> type, Effort effort) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T askAboutPicture(String instructions, String input, byte[] jpeg, Map<String, Object> schema, Class<T> type, Effort effort) {
            return JsonMapper.shared().readValue(looks.isEmpty() ? look : looks.remove(), type);
        }
    };
    private final PhotoFinder finder = new PhotoFinder(search, safety, model);

    PhotoFinderTest() throws IOException {
        when(search.search("Igel", Language.DE)).thenReturn(List.of(FIRST, SECOND));
        when(search.load(any())).thenReturn(picture());
        when(safety.objectionToPicture(any(), any())).thenReturn(Optional.empty());
    }

    @Test
    void aGoodPhotoIsShownWithItsPage() {
        PhotoFinder.Found found = finder.find("Igel", "ein Igel", AgeGroup.KID, Language.DE).orElseThrow();

        assertThat(found.shows()).isEqualTo("ein Igel im Laub");
        assertThat(found.link()).isEqualTo(new Link("Igel im Klexikon", "https://a/igel"));
        assertThat(finder.file(found.id())).isPresent();
        assertThat(finder.file("guessed")).isEmpty();
    }

    @Test
    void theBestPhotoIsShownAndNotTheFirstOne() {
        looks.addAll(List.of("{\"shows\":\"ein kleiner Igel\",\"fits\":6,\"suitable\":true}", "{\"shows\":\"ein großer Igel\",\"fits\":10,\"suitable\":true}"));

        assertThat(finder.find("Igel", "ein Igel", AgeGroup.KID, Language.DE)).get().extracting(PhotoFinder.Found::shows).isEqualTo("ein großer Igel");
    }

    @Test
    void whatCannotBeLoadedIsSkipped() {
        when(search.load(FIRST)).thenThrow(new ModelException("HTTP 500", false));

        assertThat(finder.find("Igel", "ein Igel", AgeGroup.KID, Language.DE)).isPresent();
    }

    @Test
    void nothingIsShownWithoutBothChecks() {
        when(safety.objectionToPicture(any(), any())).thenReturn(Optional.of(Objection.UNCHECKED));
        assertThat(finder.find("Igel", "ein Igel", AgeGroup.KID, Language.DE)).as("the content filter").isEmpty();

        when(safety.objectionToPicture(any(), any())).thenReturn(Optional.empty());
        look = "{\"shows\":\"ein verletzter Igel\",\"fits\":9,\"suitable\":false}";
        assertThat(finder.find("Igel", "ein Igel", AgeGroup.KID, Language.DE)).as("the model that looks at it").isEmpty();
    }

    @Test
    void nobodyGetsSomethingElseThanWanted() {
        look = "{\"shows\":\"eine Landkarte\",\"fits\":4,\"suitable\":true}";

        assertThat(finder.find("Igel", "ein Igel", AgeGroup.KID, Language.DE)).isEmpty();
        when(search.search(anyString(), any())).thenReturn(List.of());
        assertThat(finder.find("Xyz", "xyz", AgeGroup.KID, Language.DE)).isEmpty();
    }

    private static byte[] picture() throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(20, 10, BufferedImage.TYPE_INT_RGB), "png", file);
        return file.toByteArray();
    }
}
