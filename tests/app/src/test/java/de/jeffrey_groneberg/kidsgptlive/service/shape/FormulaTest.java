package de.jeffrey_groneberg.kidsgptlive.service.shape;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class FormulaTest {
    @Test
    void theStepsCanBeCalculatedWithAStack() {
        assertThat(Formula.parse("2*sin(t)-i%2", "t", "i").steps()).containsExactly(2.0, "t", "sin", "*", "i", 2.0, "mod", "-");
    }

    @Test
    void goMovesSoftlyAndThenStays() {
        Formula formula = Formula.parse("go(1,3,2,4)", "t");

        assertThat(formula.value(0)).isEqualTo(1);
        assertThat(formula.value(3)).isEqualTo(2);
        assertThat(formula.value(9)).isEqualTo(3);
        assertThat(formula.steps()).containsExactly(1.0, 3.0, 2.0, 4.0, "t", "go");
    }

    @Test
    void minAndMaxTakeSeveralNumbers() {
        assertThat(Formula.parse("max(1,5,3)").value()).isEqualTo(5);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1 + 2 * 3 | 7", "(1 + 2) * 3 | 9", "2 ^ 3 ^ 2 | 512", "-2 ^ 2 | -4", "8 / 4 / 2 | 1", "2 * -3 | -6",
            "max(2, min(9, 5)) | 5", "mod(-1, 4) | 3", "cos(pi) | -1", "sqrt(abs(-16)) | 4",
            "3 * (1 + 1 > 1) | 3", "3 * (2 < 1) | 0", "2 >= 1 | 1"})
    void calculatesLikeInSchool(String formula, double result) {
        assertThat(Formula.parse(formula).value()).isEqualTo(result, within(1e-9));
    }

    @Test
    void usesTheVariablesInTheirOrder() {
        assertThat(Formula.parse("x - y", "x", "y").value(5, 3)).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1 +", "(1", "1 2", "z", "sin 1", "System.exit(0)", "a.b()", "1..2"})
    void refusesEverythingThatIsNotAFormula(String formula) {
        assertThatIllegalArgumentException().isThrownBy(() -> Formula.parse(formula, "x"));
    }

    @Test
    void refusesEndlessBrackets() {
        assertThatIllegalArgumentException().isThrownBy(() -> Formula.parse("(".repeat(100) + "1" + ")".repeat(100)));
    }
}
