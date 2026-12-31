package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.concurrent.atomic.AtomicInteger;

import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen.Activity;
import org.junit.jupiter.api.Test;

class WorksTest {
    private final TalkScreen screen = mock(TalkScreen.class);
    private final Works works = new Works(screen);
    private final AtomicInteger stopped = new AtomicInteger();

    @Test
    void theScreenShowsItUntilTheLastOneIsOver() {
        Works.Work dragon = works.begin(Activity.PAINTING, "Drache", null);
        Works.Work cat = works.begin(Activity.PAINTING, "Katze", null);
        dragon.finish();
        verify(screen, never()).finish(Activity.PAINTING);

        cat.finish();
        cat.finish();

        verify(screen, times(1)).begin(Activity.PAINTING, "Drache");
        verify(screen, times(1)).finish(Activity.PAINTING);
        assertThat(works.isIdle()).isTrue();
    }

    @Test
    void whatIsCalledOffStopsOnlyOnce() {
        Works.Work work = works.begin(Activity.THINKING, "Wie wird das Wetter?", stopped::incrementAndGet);

        work.callOff();
        work.callOff();

        assertThat(stopped).hasValue(1);
        assertThat(work.isWanted()).isFalse();
        verify(screen).finish(Activity.THINKING);
    }

    @Test
    void whoeverDoesNotWantTheWishDoesNotWantItsPictureEither() {
        Works.Work wish = works.begin(Activity.THINKING, "Mal ein Haus!", () -> { });
        Works.Work picture = works.begin(Activity.PAINTING, "Haus", stopped::incrementAndGet);
        wish.leadsTo(picture);
        wish.finish();

        wish.callOff();

        assertThat(picture.isWanted()).isFalse();
        assertThat(stopped).hasValue(1);
        assertThat(works.isIdle()).isTrue();
    }

    @Test
    void whatIsAlreadyFinishedCannotBeCalledOff() {
        Works.Work work = works.begin(Activity.THINKING, "Wie wird das Wetter?", stopped::incrementAndGet);
        work.finish();

        work.callOff();

        assertThat(stopped).hasValue(0);
    }
}
