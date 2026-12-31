package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.ArrayList;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen.Activity;

/**
 * Everything the assistant is busy with at the moment. The voice model never tells that somebody does not want something
 * any more, so it is remembered here what is going on and how it can be stopped. The screen shows it.
 *
 * <p>Like the talk itself, it lives in the mailbox: its methods are only called there.
 */
final class Works {
    private final TalkScreen screen;
    private final List<Work> running = new ArrayList<>();

    Works(TalkScreen screen) {
        this.screen = screen;
    }

    /**
     * @param about  what it is about, in the words of the person or as a short title
     * @param callOff stops it, or null if nobody can call it off
     */
    Work begin(Activity activity, String about, Runnable callOff) {
        Work work = new Work(activity, about, callOff);
        boolean first = running.stream().noneMatch(other -> other.activity == activity);
        running.add(work);
        if (first) {
            screen.begin(activity, activity == Activity.THINKING ? null : about);
        }
        return work;
    }

    boolean isIdle() {
        return running.isEmpty();
    }

    /** The newest work that takes longer than a moment. The assistant shows it with its whole body. Null if there is none. */
    Work longWork() {
        return running.reversed().stream().filter(work -> work.activity != Activity.THINKING).findFirst().orElse(null);
    }

    List<Work> thatCanBeCalledOff() {
        return running.stream().filter(work -> work.callOff != null).toList();
    }

    final class Work {
        private final Activity activity;
        private final String about;
        private final Runnable callOff;
        /** What was begun because of this. Whoever does not want this does not want that either. */
        private final List<Work> results = new ArrayList<>();
        private volatile boolean wanted = true;

        private Work(Activity activity, String about, Runnable callOff) {
            this.activity = activity;
            this.about = about;
            this.callOff = callOff;
        }

        Activity activity() {
            return activity;
        }

        String about() {
            return about;
        }

        /** Can be asked by every thread. */
        boolean isWanted() {
            return wanted;
        }

        void leadsTo(Work result) {
            results.add(result);
        }

        /** It is over. Does nothing if that is already known. */
        void finish() {
            if (running.remove(this) && running.stream().noneMatch(other -> other.activity == activity)) {
                screen.finish(activity);
            }
        }

        /** Nobody wants it any more. */
        void callOff() {
            wanted = false;
            if (running.contains(this)) {
                finish();
                callOff.run();
            }
            results.forEach(Work::callOff);
        }
    }
}
