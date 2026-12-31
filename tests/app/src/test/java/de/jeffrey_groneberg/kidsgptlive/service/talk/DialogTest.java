package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import org.junit.jupiter.api.Test;

class DialogTest {
    private final Dialog dialog = new Dialog(List.of());

    @Test
    void aPauseEndsATurn() {
        dialog.add(Speaker.PERSON, " Warum ist", 0);
        dialog.add(Speaker.PERSON, " der Himmel blau?", 400);

        assertThat(dialog.takeFinished(Speaker.PERSON, 1000)).isNull();
        assertThat(dialog.takeFinished(Speaker.PERSON, 1400).text()).isEqualTo("Warum ist der Himmel blau?");
        assertThat(dialog.takeFinished(Speaker.PERSON, 9000)).isNull();
    }

    @Test
    void bothCanSpeakAtTheSameTime() {
        dialog.add(Speaker.ASSISTANT, " Weil das", 0);
        dialog.add(Speaker.PERSON, " Stopp", 50);
        dialog.add(Speaker.ASSISTANT, " Licht", 100);

        assertThat(dialog.current(Speaker.ASSISTANT)).isEqualTo("Weil das Licht");
        assertThat(dialog.asText()).isEqualTo("Assistant: Weil das Licht\nPerson: Stopp\n");
    }

    @Test
    void theQuestionStaysBeforeTheAnswerEvenIfItEndsLater() {
        dialog.add(Speaker.PERSON, " Werde ein", 0);
        dialog.add(Speaker.ASSISTANT, " Au ja!", 100);
        dialog.add(Speaker.PERSON, " Schwein", 200);

        dialog.take(Speaker.ASSISTANT);
        dialog.take(Speaker.PERSON);

        assertThat(dialog.asText()).isEqualTo("Person: Werde ein Schwein\nAssistant: Au ja!\n");
    }
}
