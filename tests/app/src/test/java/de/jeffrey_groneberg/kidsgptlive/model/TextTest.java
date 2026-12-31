package de.jeffrey_groneberg.kidsgptlive.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The compiler already makes sure that no text is missing. This finds what it cannot see. */
class TextTest {
    @ParameterizedTest
    @EnumSource(Text.class)
    void everyLanguageSaysTheSame(Text text) {
        Object[] values = {"<first>", "<second>"};
        for (String value : new String[] {"<first>", "<second>"}) {
            assertThat(text.in(Language.EN, values).contains(value)).as("%s in English", value).isEqualTo(text.in(Language.DE, values).contains(value));
        }
    }
}
