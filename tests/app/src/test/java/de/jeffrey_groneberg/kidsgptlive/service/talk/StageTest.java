package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import org.junit.jupiter.api.Test;

/** Everything runs in one thread here. The tests play the director and decide when it answers. */
class StageTest {
    private record Question(SceneService.Moment moment, SceneService.Audience audience) {
    }

    private static final SceneElement FIRST = new SceneElement.Length(5);
    private static final SceneElement SECOND = new SceneElement.Length(8);

    private boolean somebodySpeaks;
    private long time;
    private final TalkScreen screen = mock(TalkScreen.class);
    private final List<Question> asked = new ArrayList<>();
    private SceneService.Glance glance;
    private final SceneService director = new SceneService() {
        @Override
        public void warmUp(Moment moment) {
        }

        @Override
        public Optional<Glance> glance(Moment moment) {
            return Optional.ofNullable(glance);
        }

        @Override
        public void direct(Moment moment, Audience audience) {
            asked.add(new Question(moment, audience));
        }
    };
    private final Stage stage = new Stage(director, screen, AgeGroup.KID, Language.DE,
            new StageSize(1, 1.3), Runnable::run, Runnable::run, idea -> { }, () -> somebodySpeaks, () -> time);

    @Test
    void theDirectorKnowsWhatIsVisible() {
        stage.follow("Person: Sei ein Elefant", false);
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(FIRST, "{\"thing\":\"elefant\"}");

        stage.follow("Person: Größer!", false);

        assertThat(asked.getLast().moment().visible()).contains("{\"thing\":\"elefant\"}");
    }

    @Test
    void halfASentenceDoesNotBecomeAScene() {
        stage.follow("Person: Erzähl mir ganz viel über V", false);
        time += 200;
        stage.follow("Person: Erzähl mir ganz viel über Vulkane.", false);

        assertThat(asked.getFirst().audience().isWaiting()).as("nobody needs the letter V").isFalse();
        assertThat(asked.getLast().moment().coming()).as("so there is nothing that the director could keep").isEmpty();
    }

    @Test
    void theFirstThingIsThereWhileTheDirectorThinks() {
        glance = new SceneService.Glance(FIRST, "{\"thing\":\"fisch\"}");
        stage.follow("Person: Wie atmet ein Fisch?", false);

        var order = inOrder(screen);
        order.verify(screen).beginScene();
        order.verify(screen).scene(FIRST);

        asked.getFirst().audience().hasIdea("Wasser strömt durch die Kiemen");
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(SECOND, "{2}");

        order.verify(screen).imagine();
        verify(screen, never()).scene(SECOND);

        time += 2_000;
        stage.goOn();
        order.verify(screen).beginScene();
        order.verify(screen).scene(SECOND);
    }

    @Test
    void theDirectorOnlyThinksLongWhenThereIsTime() {
        glance = new SceneService.Glance(FIRST, "{1}");
        stage.follow("Person: Wie atmet ein Fisch?", false);
        stage.follow("Person: Wie atmet ein Fisch? Assistant: Mit Kiemen", true);
        asked.getLast().audience().sceneBegins();
        asked.getLast().audience().show(SECOND, "{2}");
        time += 2_000;
        stage.goOn();
        stage.follow("Person: Warum?", false);

        assertThat(asked).extracting(question -> question.moment().hurried()).containsExactly(false, true, true);
    }

    @Test
    void aGuessNeverReplacesAScene() {
        stage.follow("Person: Wie atmet ein Fisch?", false);
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(SECOND, "{2}");
        glance = new SceneService.Glance(FIRST, "{1}");

        stage.follow("Person: Und warum ist das Wasser nass?", false);

        verify(screen, never()).scene(FIRST);
    }

    @Test
    void aWrongGuessLeavesWhenNothingHasToBeSeen() {
        glance = new SceneService.Glance(FIRST, "{1}");
        stage.follow("Person: Ich hab dich lieb", false);

        asked.getFirst().audience().nothingToShow();

        verify(screen).clear();
    }

    @Test
    void aSceneGoesOnUntilTheNextDecision() {
        stage.follow("Person: Wie fliegt ein Vogel?", false);
        SceneService.Audience first = asked.getFirst().audience();
        first.sceneBegins();
        time += 2_000;
        stage.follow("Person: Aha.", false);
        first.show(FIRST, "{1}");

        asked.getLast().audience().nothingChanges();
        first.show(SECOND, "{2}");
        stage.goOn();

        verify(screen).scene(FIRST);
        verify(screen).scene(SECOND);
        verify(screen, never()).clear();
    }

    @Test
    void aSlowSceneForAnOldQuestionIsNeverShown() {
        stage.follow("Person: Wie fliegt ein Vogel?", false);
        stage.follow("Person: Nein, ein Flugzeug!", false);

        asked.getFirst().audience().hasIdea("ein Vogel");
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(FIRST, "{1}");
        asked.getLast().audience().hasIdea("ein Flugzeug");

        assertThat(asked.getFirst().audience().isWaiting()).isFalse();
        verify(screen, never()).beginScene();
    }

    @Test
    void aSceneComesAlthoughSomebodyHasSaidMhmInTheMeantime() {
        stage.follow("Person: Erzähl mir was über Vulkane!", false);
        asked.getFirst().audience().hasIdea("ein Vulkan");
        stage.follow("Person: Mhm", false);
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(FIRST, "{1}");
        verify(screen, never()).beginScene();
        assertThat(asked.getLast().moment().coming()).isEqualTo("ein Vulkan");

        asked.getLast().audience().nothingChanges();

        var order = inOrder(screen);
        order.verify(screen).beginScene();
        order.verify(screen).scene(FIRST);
    }

    @Test
    void theAnswerIsOnlyLookedAtIfTheQuestionGaveNoIdea() {
        stage.follow("Person: Erzähl mir was!", false);
        assertThat(stage.isOpenForIdeas()).isFalse();
        asked.getFirst().audience().nothingChanges();
        assertThat(stage.isOpenForIdeas()).isTrue();

        stage.follow("Assistant: Vulkane spucken Lava.", false);
        assertThat(stage.isOpenForIdeas()).isFalse();
        asked.getLast().audience().hasIdea("ein Vulkan");
        assertThat(stage.isOpenForIdeas()).isFalse();
    }

    @Test
    void anOldSceneLeavesAlsoIfSomebodySpeaksAgainInTheMeantime() {
        stage.follow("Person: Sei ein Haus", false);
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(FIRST, "{1}");
        stage.follow("Person: Mach das weg!", false);
        time += 2_000;
        stage.follow("Person: Und dann?", false);

        asked.get(1).audience().nothingToShow();
        asked.get(2).audience().sceneBegins();
        asked.get(2).audience().show(SECOND, "{2}");

        var order = inOrder(screen);
        order.verify(screen).clear();
        order.verify(screen).beginScene();
    }

    @Test
    void anOutdatedDecisionNeverRemovesAPaintedPicture() {
        stage.follow("Person: Sei ein Haus", false);
        stage.follow("Person: Und mal mir eins!", false);
        stage.showsPicture("Haus");

        asked.getFirst().audience().nothingToShow();

        verify(screen, never()).clear();
    }

    @Test
    void noSceneBeginsWhileSomebodySpeaks() {
        stage.follow("Person: Sei ein Pferd", false);
        somebodySpeaks = true;
        asked.getFirst().audience().sceneBegins();
        asked.getFirst().audience().show(FIRST, "{1}");
        stage.goOn();
        verify(screen, never()).beginScene();

        somebodySpeaks = false;
        asked.getFirst().audience().show(SECOND, "{2}");
        stage.goOn();

        var order = inOrder(screen);
        order.verify(screen).beginScene();
        order.verify(screen).scene(FIRST);
        order.verify(screen).scene(SECOND);
    }

    @Test
    void whatWaitedIsForgottenWhenThePersonHasChangedTheirMind() {
        stage.follow("Person: Sei ein Pferd", false);
        somebodySpeaks = true;
        asked.getFirst().audience().sceneBegins();

        stage.follow("Person: Nein, doch ein Dino!", false);
        somebodySpeaks = false;
        stage.goOn();

        verify(screen, never()).beginScene();
    }

    @Test
    void aNewSceneReplacesTheOldOne() {
        stage.follow("Person: Wie fliegt ein Vogel?", false);
        SceneService.Audience first = asked.getFirst().audience();
        first.sceneBegins();
        stage.follow("Person: Und ein Flugzeug?", false);
        asked.getLast().audience().sceneBegins();
        asked.getLast().audience().show(SECOND, "{2}");

        first.show(FIRST, "{1}");

        assertThat(first.isWaiting()).isFalse();
        verify(screen, never()).scene(FIRST);
        verify(screen).scene(SECOND);
    }

    @Test
    void theDropComesBackWhenNothingHasToBeSeen() {
        stage.showsPicture("Ein Drache");
        stage.follow("Person: Danke, tschüss!", false);
        assertThat(asked.getFirst().moment().visible()).contains("Ein Drache");

        asked.getFirst().audience().nothingToShow();

        var order = inOrder(screen);
        order.verify(screen).clear();
        order.verifyNoMoreInteractions();
    }
}
