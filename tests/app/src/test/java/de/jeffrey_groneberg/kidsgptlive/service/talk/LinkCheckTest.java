package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Link;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class LinkCheckTest {
    private static final Link GOOD = new Link("Igel", "https://klexikon.zum.de/wiki/Igel");
    private static final Link OTHER = new Link("Shop", "https://shop.example.com/igel");

    private int chosen = 1;

    private final LinkCheck check = new LinkCheck(new TextModel() {
        @Override
        public <T> T ask(String instructions, String input, Map<String, Object> schema, Class<T> type, Effort effort) {
            if (chosen < 0) {
                throw new ModelException("No answer", false);
            }
            return JsonMapper.shared().readValue("{\"number\":" + chosen + "}", type);
        }

        @Override
        public <T> T askAboutPicture(String instructions, String input, byte[] jpeg, Map<String, Object> schema, Class<T> type, Effort effort) {
            throw new UnsupportedOperationException();
        }
    });

    @Test
    void theModelChoosesThePage() {
        chosen = 2;

        assertThat(check.best(List.of(OTHER, GOOD), "Igel?", AgeGroup.KID)).contains(GOOD);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 7, -1})
    void whenInDoubtThereIsNoLink(int answer) {
        chosen = answer;

        assertThat(check.best(List.of(OTHER, GOOD), "Igel?", AgeGroup.KID)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://klexikon.zum.de/", "https://192.168.0.1/", "https://localhost/", "https://klexikon.zum.de@evil.example.com/",
            "https://evil.example.com:8443/", "javascript:alert(1)", "https://xn--klexikn-m4a.de/", "kein link"})
    void addressesWithTricksAreNeverShown(String address) {
        assertThat(check.best(List.of(new Link("Igel", address)), "Igel?", AgeGroup.KID)).isEmpty();
    }
}
