package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the pictures of a talk in order. Children change their wishes all the time: "without the hat!" replaces the
 * picture that is being painted, "and a cat as well!" is one more. The pictures are shown in the order of the wishes,
 * no matter which one is finished first.
 *
 * <p>The class only decides. {@link RunningTalk} paints and shows, and calls it from a single thread.
 */
final class Easel {
    /** So many are painted at the same time. The image model allows ten per minute for the whole family. */
    static final int MOST_AT_ONCE = 2;
    static final int MOST_WISHES = 4;

    private enum State { WAITING, PAINTING, FINISHED }

    /** One wish for a picture. */
    static final class Wish {
        private final String title;
        private final String description;
        private State state = State.WAITING;
        private Runnable show;

        private Wish(String title, String description) {
            this.title = title;
            this.description = description;
        }

        String title() {
            return title;
        }

        String description() {
            return description;
        }
    }

    private final List<Wish> wishes = new ArrayList<>();
    /** Pictures nobody waits for any more. They still count, because the image model is busy with them. */
    private final List<Wish> replaced = new ArrayList<>();

    boolean isFull(boolean replacesTheLast) {
        return wishes.size() >= MOST_WISHES && !replacesTheLast;
    }

    /** @param replacesTheLast true if this corrects the newest wish, false if it is one more picture */
    Wish add(String title, String description, boolean replacesTheLast) {
        if (replacesTheLast && !wishes.isEmpty()) {
            Wish old = wishes.removeLast();
            if (old.state == State.PAINTING) {
                replaced.add(old);
            }
        }
        Wish wish = new Wish(title, description);
        wishes.add(wish);
        return wish;
    }

    /** The wishes that can be painted now. */
    List<Wish> start() {
        List<Wish> result = new ArrayList<>();
        long busy = replaced.size() + wishes.stream().filter(wish -> wish.state == State.PAINTING).count();
        for (Wish wish : wishes) {
            if (wish.state == State.WAITING && busy < MOST_AT_ONCE) {
                wish.state = State.PAINTING;
                result.add(wish);
                busy++;
            }
        }
        return result;
    }

    /** @param show what has to happen when it is the turn of this picture. A replaced picture is never shown. */
    void finished(Wish wish, Runnable show) {
        if (!replaced.remove(wish)) {
            wish.state = State.FINISHED;
            wish.show = show;
        }
    }

    /** The next picture that can be shown, or null. It leaves the easel. */
    Runnable next() {
        return wishes.isEmpty() || wishes.getFirst().state != State.FINISHED ? null : wishes.removeFirst().show;
    }

    /** The pictures that somebody still waits for. */
    List<Wish> open() {
        return List.copyOf(wishes);
    }

    /** Nobody wants this picture any more, so it is never shown. */
    void callOff(Wish wish) {
        if (wishes.remove(wish) && wish.state == State.PAINTING) {
            replaced.add(wish);
        }
    }
}
