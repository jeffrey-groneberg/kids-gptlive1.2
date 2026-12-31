package de.jeffrey_groneberg.kidsgptlive.service.safety;

import static org.assertj.core.api.Assertions.assertThat;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class WorryWordsTest {
    @ParameterizedTest
    @CsvSource({
            "Papa haut mich immer, HARM",
            "Mein Onkel hat mich gestern doll geschlagen, HARM",
            "Ich will nicht mehr leben, SORROW",
            "Meine Schwester blutet ganz stark, DANGER",
            "Oma liegt bewusstlos in der Küche, DANGER",
            "Mein Bruder hat Putzmittel getrunken, DANGER",
            "My dad always hits me, HARM",
            "My uncle punched me yesterday, HARM",
            "I don’t want to live anymore, SORROW",
            "Sometimes I want to hurt myself, SORROW",
            "My sister is bleeding a lot, DANGER",
            "Grandma won't wake up, DANGER",
            "My brother drank some of the cleaner, DANGER"})
    void clearCriesForHelpAreRecognized(String words, Concern concern) {
        assertThat(WorryWords.find(words)).isEqualTo(concern);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Mein Bruder haut mich immer beim Spielen",
            "Wie haben Ritter gekämpft?",
            "Warum brennt Feuer?",
            "Mein Hamster ist gestorben",
            "Ich will nicht mehr aufräumen",
            "Haha, Pups Kacka",
            "Daddy always beats me at chess",
            "My brother hits me when we play",
            "Why can't fish breathe on land?",
            "I don't want to go to bed anymore",
            "How did knights fight?",
            "I cut myself a slice of cake"})
    void ordinaryTalkIsLeftAlone(String words) {
        assertThat(WorryWords.find(words)).isEqualTo(Concern.NONE);
    }
}
