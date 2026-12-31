package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.scene.SceneElement;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps what can be seen in step with the talk. Whenever something new was said, it asks the director, who decides
 * about everything. This class only makes sure that decisions take effect in the right order.
 *
 * <p>People say the next thing while the scene for the last one is still being written. Nobody can know yet whether that
 * is only "mhm" or changes everything. So a scene waits until the director has decided about all newer words: it comes if
 * the director keeps it, and it is forgotten if not. While somebody speaks, no new scene begins at all.
 *
 * <p>The director needs some seconds. If there is only the drop until then, it turns into the thing that the words are about.
 *
 * <p>Like the talk itself, it lives in the mailbox: its methods are only called there.
 */
final class Stage {
    private static final Logger log = LoggerFactory.getLogger(Stage.class);
    private static final int MOST_CANDIDATES = 3;
    /** The first thing stays at least so long, or it would only flash up. */
    private static final long LONG_ENOUGH_TO_SEE = 1_600;
    /** So long after the director has begun to read, the speech recognition may still deliver the rest of the sentence. */
    private static final long SAME_SENTENCE = 1_000;
    private static final String NO_IDEA_YET = "a scene for the words before is just being invented";

    private final SceneService scenes;
    private final TalkScreen screen;
    private final AgeGroup age;
    private final Language language;
    private final StageSize size;
    private final Consumer<Runnable> mailbox;
    private final Executor helpers;
    private final Consumer<String> visibleNow;
    private final BooleanSupplier somebodySpeaks;
    private final LongSupplier now;

    /** What the director reads about the things that are visible. Empty if there is only the drop. */
    private final StringBuilder visible = new StringBuilder();
    /** What is not visible yet, from the oldest words to the newest ones. */
    private final Deque<Run> candidates = new ArrayDeque<>();
    private Run shown;
    private boolean openForIdeas;
    /** What can be seen while the director is still thinking. */
    private SceneService.Glance glance;
    private int asked;
    private long glanced = Long.MIN_VALUE / 2;

    /** @param visibleNow is told in one sentence what everybody can see now, so that the assistant can talk about it */
    Stage(SceneService scenes, TalkScreen screen, AgeGroup age, Language language, StageSize size, Consumer<Runnable> mailbox, Executor helpers,
          Consumer<String> visibleNow, BooleanSupplier somebodySpeaks, LongSupplier now) {
        this.scenes = scenes;
        this.screen = screen;
        this.age = age;
        this.language = language;
        this.size = size;
        this.mailbox = mailbox;
        this.helpers = helpers;
        this.visibleNow = visibleNow;
        this.somebodySpeaks = somebodySpeaks;
        this.now = now;
    }

    /** The first answer of a model takes twice as long as the others, so it is asked once before anybody waits. */
    void warmUp() {
        helpers.execute(() -> scenes.warmUp(new SceneService.Moment("Person: Hello!\n", "", "", age, language, size, true)));
    }

    /**
     * Something new was said. The director decides whether something has to be seen.
     *
     * @param answerRuns the assistant is already explaining it, so there is no time for long thoughts
     */
    void follow(String talk, boolean answerRuns) {
        openForIdeas = false;
        Run last = candidates.peekLast();
        if (!answerRuns && last != null && last.isAboutTheSentence && last.idea == null && last.steps.isEmpty()
                && now.getAsLong() - last.startedAt < SAME_SENTENCE) {
            // "Tell me about V" would become the letter V, and the volcano that was meant would wait behind it.
            end(candidates.removeLast());
        }
        String coming = candidates.isEmpty() ? "" : candidates.reversed().stream().map(run -> run.idea).filter(Objects::nonNull)
                .findFirst().orElse(NO_IDEA_YET);
        Run run = new Run(!answerRuns);
        candidates.add(run);
        if (candidates.size() > MOST_CANDIDATES) {
            candidates.remove().over = true;
        }
        // On an empty stage the first thing is there at once, so the director can think in the meantime. But who asks "why?" again and
        // again gets short answers, and a better picture after the answer would be of no use.
        perform(run, talk, coming, answerRuns || shown != null);
        if (!answerRuns) {
            prepare(talk);
        }
    }

    /** The director needs a moment. Until then there is already something to look at. */
    private void prepare(String talk) {
        glance = null;
        int mine = ++asked;
        if (visible.isEmpty()) {
            helpers.execute(() -> scenes.glance(new SceneService.Moment(talk, "", "", age, language, size, true)).ifPresent(found -> mailbox.accept(() -> {
                if (mine == asked) {
                    glance = found;
                    goOn();
                }
            })));
        }
    }

    /** The director had nothing to show for the last words. Perhaps the answer gives an idea. */
    boolean isOpenForIdeas() {
        return openForIdeas;
    }

    private void perform(Run run, String talk, String coming, boolean hurried) {
        SceneService.Moment moment = new SceneService.Moment(talk, visible.toString(), coming, age, language, size, hurried);
        log.debug("The director reads:\n{}Coming: {}", talk, coming);
        helpers.execute(() -> {
            try {
                scenes.direct(moment, run);
            } catch (RuntimeException e) {
                log.warn("There is no scene: {}", e.getMessage());
                run.nothingChanges();
            }
        });
    }

    /** Has to be called often. If the newest words have led to a scene and nobody is speaking, it begins. */
    void goOn() {
        Run next = candidates.peekLast();
        if (somebodySpeaks.getAsBoolean()) {
            return;
        }
        if (glance != null && (next == null || next.steps.isEmpty()) && visible.isEmpty()) {
            log.info("The first thing is there: {}", glance.line());
            visible.append(glance.line()).append('\n');
            screen.beginScene();
            screen.scene(glance.element());
            screen.sceneComplete();
            glanced = now.getAsLong();
        }
        glance = null;
        if (next == null || next.idea == null && next.steps.isEmpty()) {
            return;
        }
        next.announce();
        if (!next.steps.isEmpty() && now.getAsLong() - glanced > LONG_ENOUGH_TO_SEE) {
            candidates.remove(next);
            endCandidates();
            end(shown);
            shown = next;
            visible.setLength(0);
            log.info("A scene begins {} ms after the words", System.currentTimeMillis() - next.began);
            screen.beginScene();
            next.steps.forEach(Runnable::run);
        }
    }

    /** A painted picture or a photo fills the stage. */
    void showsPicture(String title) {
        endAll();
        visible.append("a large picture: ").append(title);
    }

    /** The assistant shows with its whole body what it is working on. */
    void isNeeded() {
        endAll();
    }

    /** What is not visible yet belongs to an answer that nobody wants to hear. */
    void forgetWhatIsComing() {
        endCandidates();
        screen.sceneStays();
    }

    void becomeRound() {
        boolean empty = visible.isEmpty();
        endAll();
        if (empty) {
            // Perhaps an idea has already begun to form.
            screen.sceneStays();
        } else {
            screen.clear();
        }
    }

    private void endAll() {
        glance = null;
        asked++;
        endCandidates();
        end(shown);
        shown = null;
        visible.setLength(0);
    }

    private void endCandidates() {
        candidates.forEach(Stage::end);
        candidates.clear();
    }

    private static void end(Run run) {
        if (run != null) {
            run.over = true;
        }
    }

    /** One decision of the director. */
    private final class Run implements SceneService.Audience {
        private final long began = System.currentTimeMillis();
        private final long startedAt = now.getAsLong();
        /** The person has just said it. Otherwise it is about the answer. */
        private final boolean isAboutTheSentence;
        /** What will be seen as soon as the scene may begin. */
        private final List<Runnable> steps = new ArrayList<>();
        private volatile boolean over;
        private String idea;
        private boolean announced;

        private Run(boolean isAboutTheSentence) {
            this.isAboutTheSentence = isAboutTheSentence;
        }

        @Override
        public boolean isWaiting() {
            return !over;
        }

        /** Decisions are made by other threads, so they go through the mailbox like everything else. */
        private void decided(Runnable work) {
            mailbox.accept(() -> {
                if (!over) {
                    work.run();
                    goOn();
                }
            });
        }

        /** Whatever was decided about older words does not matter any more. */
        private void replaceOlderOnes() {
            while (!candidates.isEmpty() && candidates.peek() != this) {
                candidates.remove().over = true;
            }
        }

        private void announce() {
            if (!announced && idea != null) {
                announced = true;
                screen.imagine();
                visibleNow.accept(idea);
            }
        }

        @Override
        public void hasIdea(String text) {
            decided(() -> {
                log.info("An idea after {} ms: {}", System.currentTimeMillis() - began, text);
                idea = text;
                replaceOlderOnes();
            });
        }

        @Override
        public void sceneBegins() {
            decided(this::replaceOlderOnes);
        }

        @Override
        public void show(SceneElement element, String line) {
            step(() -> {
                if (!visible.toString().contains(line)) {
                    visible.append(line).append('\n');
                }
                screen.scene(element);
            });
        }

        @Override
        public void sceneIsComplete() {
            step(screen::sceneComplete);
        }

        private void step(Runnable work) {
            decided(() -> {
                if (this == shown) {
                    work.run();
                } else {
                    steps.add(work);
                }
            });
        }

        /** What nobody wants to see any more leaves at once, also while somebody speaks. */
        @Override
        public void nothingToShow() {
            decided(() -> {
                log.info("Nothing has to be seen, decided after {} ms", System.currentTimeMillis() - began);
                replaceOlderOnes();
                candidates.remove(this);
                over = true;
                List<Run> newer = List.copyOf(candidates);
                candidates.clear();
                becomeRound();
                candidates.addAll(newer);
                openForIdeas = candidates.isEmpty();
            });
        }

        @Override
        public void nothingChanges() {
            decided(() -> {
                candidates.remove(this);
                over = true;
                log.info("The scene stays, decided after {} ms", System.currentTimeMillis() - began);
                if (candidates.isEmpty()) {
                    openForIdeas = true;
                    screen.sceneStays();
                }
            });
        }
    }
}
