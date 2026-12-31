package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class EaselTest {
    private final Easel easel = new Easel();
    private final List<String> shown = new ArrayList<>();

    @Test
    void aCorrectionReplacesThePictureThatIsBeingPainted() {
        Easel.Wish italy = wish("mit Italien", false);
        Easel.Wish without = wish("ohne Italien", true);

        finish(without);
        finish(italy);

        assertThat(shown).containsExactly("ohne Italien");
        assertThat(easel.open()).isEmpty();
    }

    @Test
    void additionalPicturesAreAllShownInTheOrderOfTheWishes() {
        Easel.Wish dog = wish("Hund", false);
        Easel.Wish cat = wish("Katze", false);

        finish(cat);
        assertThat(shown).as("the dog was wished first").isEmpty();
        finish(dog);

        assertThat(shown).containsExactly("Hund", "Katze");
    }

    @Test
    void aPictureThatIsCalledOffIsNeverShown() {
        Easel.Wish dragon = wish("Drache", false);
        Easel.Wish cat = wish("Katze", false);

        easel.callOff(dragon);
        finish(dragon);
        finish(cat);

        assertThat(shown).containsExactly("Katze");
    }

    @Test
    void onlyTwoArePaintedAtTheSameTime() {
        easel.add("1", "", false);
        easel.add("2", "", false);
        easel.add("3", "", false);

        List<Easel.Wish> first = easel.start();
        assertThat(first).hasSize(2);
        assertThat(easel.start()).isEmpty();
        finish(first.getFirst());

        assertThat(easel.start()).extracting(Easel.Wish::title).containsExactly("3");
    }

    @Test
    void aReplacedPictureStillKeepsTheImageModelBusy() {
        Easel.Wish first = wish("1", false);
        wish("2", true);

        assertThat(easel.start()).isEmpty();
        easel.add("3", "", false);
        assertThat(easel.start()).isEmpty();
        finish(first);

        assertThat(easel.start()).extracting(Easel.Wish::title).containsExactly("3");
    }

    @Test
    void tooManyWishesAreRefusedButCorrectionsAreAlwaysPossible() {
        for (int i = 0; i < Easel.MOST_WISHES; i++) {
            assertThat(easel.isFull(false)).isFalse();
            easel.add("" + i, "", false);
        }

        assertThat(easel.isFull(false)).isTrue();
        assertThat(easel.isFull(true)).isFalse();
    }

    private Easel.Wish wish(String title, boolean replaces) {
        Easel.Wish wish = easel.add(title, "", replaces);
        easel.start();
        return wish;
    }

    private void finish(Easel.Wish wish) {
        easel.finished(wish, () -> shown.add(wish.title()));
        for (Runnable next = easel.next(); next != null; next = easel.next()) {
            next.run();
        }
    }
}
