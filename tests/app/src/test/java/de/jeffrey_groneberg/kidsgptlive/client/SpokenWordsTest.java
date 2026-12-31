package de.jeffrey_groneberg.kidsgptlive.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

class SpokenWordsTest {
    private static String of(String... pieces) {
        SpokenWords spoken = new SpokenWords();
        return Arrays.stream(pieces).map(spoken::in).collect(Collectors.joining());
    }

    @Test
    void aNoteOfTheModelWasNotSaidAlsoIfItArrivesInPieces() {
        assertThat(of("[mouth noise] [mouth noise]")).isEmpty();
        assertThat(of("[mouth", " noise", "] [mouth noise", "]")).isEmpty();
        assertThat(of("[unintelligible", "] Kannst du mir helfen?").strip()).isEqualTo("Kannst du mir helfen?");
        assertThat(of("Mm-hmm [mouth noise", "] ja").replaceAll("\\s+", " ")).isEqualTo("Mm-hmm ja");
    }

    @Test
    void nobodyIsIgnoredBecauseANoteHasNoEnd() {
        assertThat(of("[mouth noise", "Kannst du das Bild", " noch einmal malen?")).endsWith("noch einmal malen?");
    }

    @Test
    void wordsKeepTheirSpaces() {
        assertThat(of("Kannst", " du", " mir", " helfen", "?")).isEqualTo("Kannst du mir helfen?");
    }
}
