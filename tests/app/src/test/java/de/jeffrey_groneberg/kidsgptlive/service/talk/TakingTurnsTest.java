package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Budget;
import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.ScreenColor;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import de.jeffrey_groneberg.kidsgptlive.model.scene.StageSize;
import de.jeffrey_groneberg.kidsgptlive.service.HistoryService;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService.Visitor;
import de.jeffrey_groneberg.kidsgptlive.service.SafetyService;
import de.jeffrey_groneberg.kidsgptlive.service.SceneService;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import de.jeffrey_groneberg.kidsgptlive.service.UsageService;
import de.jeffrey_groneberg.kidsgptlive.service.port.ImageModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkAgent;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.WebSearch;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Who speaks when. The test decides what time it is and when the helpers are finished, so a pause is exactly as long as it says. */
class TakingTurnsTest {
    private static final int TICK = 20;
    private static final byte[] VOICE = tone(4800);
    private static final byte[] SILENCE = new byte[4800];

    private final ByHand mailbox = new ByHand();
    private final ByHand helpers = new ByHand();
    private final WishReader wishes = mock(WishReader.class);
    private final TalkScreen screen = mock(TalkScreen.class);
    private long time = 1_000_000;
    private boolean helpersAreSlow;
    private Runnable tick;
    private VoiceModel.Listener model;
    private RunningTalk talk;

    /** Does nothing until it's told to. */
    private static final class ByHand extends AbstractExecutorService {
        private final Queue<Runnable> tasks = new ArrayDeque<>();

        private boolean work() {
            Runnable task = tasks.poll();
            if (task != null) {
                task.run();
            }
            return task != null;
        }

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }
    }

    @BeforeEach
    void begin() throws IOException {
        SafetyService safety = mock(SafetyService.class);
        when(safety.concern(any(), any(), any())).thenReturn(Concern.NONE);
        UsageService usage = mock(UsageService.class);
        when(usage.budget()).thenReturn(new Budget(0, 0));
        TalkAgent agent = mock(TalkAgent.class);
        when(agent.start(any(), any(), anyBoolean(), any())).thenReturn(mock(TalkAgent.Helper.class));
        when(wishes.read(any(), any(), any())).thenReturn(WishReader.Wishes.GO_ON);
        Clock clock = mock(Clock.class);
        when(clock.millis()).thenAnswer(call -> time);
        ScheduledExecutorService ticks = mock(ScheduledExecutorService.class);
        when(ticks.scheduleAtFixedRate(any(), anyLong(), anyLong(), any())).thenAnswer(call -> {
            tick = call.getArgument(0);
            return mock(ScheduledFuture.class);
        });
        VoiceModel voiceModel = (instructions, listener) -> {
            model = listener;
            return mock(VoiceModel.Conversation.class);
        };
        TalkTools tools = new TalkTools(voiceModel, new Clips(JsonMapper.shared()), mock(ImageModel.class), safety, mock(SceneService.class),
                mock(HistoryService.class), agent, mock(WebSearch.class), mock(PhotoReader.class), mock(PhotoFinder.class), mock(LinkCheck.class), wishes,
                mock(Summarizer.class), usage, new Telemetry(OpenTelemetry.noop()), new AssistProperties(null, new AssistProperties.Talk(45), Map.of()),
                ticks, clock);
        talk = new RunningTalk(tools, new Talk(new Profile("Mia", ScreenColor.BLUE, AgeGroup.KID, 1), "Neu", Instant.now()), FamilySettings.DEFAULT,
                new Visitor("mia", null, new StageSize(1, 1.3), Language.DE, ZoneId.of("Europe/Berlin")), "photo-token", screen, () -> { }, mailbox, helpers);
        talk.start();
        settle();
        model.onReady();
        pass(200);
    }

    private static byte[] tone(int bytes) {
        byte[] sound = new byte[bytes];
        for (int i = 0; i < sound.length; i += 4) {
            // A loud 6 kHz tone.
            sound[i + 1] = 40;
            sound[i + 3] = -40;
        }
        return sound;
    }

    /** Everybody does what has to be done right now. */
    private void settle() {
        while (mailbox.work() || !helpersAreSlow && helpers.work()) {
        }
    }

    private void pass(int milliseconds) {
        for (int i = 0; i < milliseconds; i += TICK) {
            time += TICK;
            tick.run();
            settle();
        }
    }

    /** The microphone sends pieces of 40 ms. */
    private void childSpeaks(int milliseconds) {
        for (int i = 0; i < milliseconds; i += 40) {
            talk.hear(tone(1920));
            pass(40);
        }
    }

    private void heard(String words) {
        model.onHeard(words);
        settle();
    }

    private void modelWrites(String words) {
        model.onSpoken(words, 0, 100);
        settle();
    }

    /** GPT-Live sends pieces of 100 ms. */
    private void modelSends(byte[] sound, int pieces) {
        for (int i = 0; i < pieces; i++) {
            model.onSound(sound);
            settle();
            pass(100);
        }
    }

    /** The words arrive a little earlier than their sound. */
    private void modelSays(String words) {
        modelWrites(words);
        pass(200);
        modelSends(VOICE, 5);
    }

    @Test
    void anOldAnswerIsNotPlayedOnlyBecauseTheHelperReadsSlowly() {
        childSpeaks(320);
        modelSays("Die Erde ist tief unten heiß. ");
        childSpeaks(480);
        heard("Ich will ");
        childSpeaks(480);
        pass(860);
        heard("lieber was über Pinguine wissen.");

        helpersAreSlow = true;
        pass(1300);
        verify(screen, never()).play(VOICE);

        helpersAreSlow = false;
        pass(3000);
        verify(screen, never()).play(VOICE);
    }

    @Test
    void aClearStopNeedsNoModel() {
        modelSays("Vulkane sind Berge. ");
        helpersAreSlow = true;

        heard("Hör");
        verify(screen, never()).silence();
        heard(" auf");

        verify(screen).silence();
    }

    @Test
    void beQuietAlsoCountsIfTheSentenceGoesOn() {
        when(wishes.read(any(), any(), any())).thenReturn(new WishReader.Wishes(WishReader.Speech.BE_QUIET, List.of()));
        modelSays("Vulkane sind Berge. ");
        modelSays("Vulkane sind Berge. ");
        heard("Hör auf. ");
        pass(1000);
        clearInvocations(screen);

        heard("Sei mal leise.");
        // GPT-Live sends silence between two answers.
        for (int i = 0; i < 4; i++) {
            model.onSound(SILENCE);
        }
        modelWrites("Und außerdem ");
        helpersAreSlow = true;
        modelSends(VOICE, 5);
        verify(screen, never()).play(VOICE);

        helpersAreSlow = false;
        pass(5000);
        verify(screen, never()).play(VOICE);
    }

    @Test
    void whoeverStopsInTheMiddleOfASentenceHasTimeToThink() {
        childSpeaks(300);
        heard("Kannst du mir zeigen, wie ");
        pass(1200);

        modelSays("Was möchtest du sehen? ");
        pass(1000);
        verify(screen, never()).play(VOICE);

        pass(1000);
        verify(screen, atLeastOnce()).play(VOICE);
    }

    @Test
    void aLongPauseDoesNotTearASentenceApart() {
        childSpeaks(800);
        heard("Was ist schwerer ");
        pass(1200);
        childSpeaks(300);
        modelSays("Welche zwei Dinge meinst du? ");
        heard("ein Auto ");
        pass(1500);
        verify(screen, never()).play(VOICE);

        childSpeaks(800);
        heard("oder ein Elefant?");
        pass(5000);

        verify(wishes).fits(contains("ein Elefant"), contains("Welche zwei Dinge"));
        verify(screen, never()).play(VOICE);
    }

    @Test
    void whoeverSaysMhmOnlyListens() {
        modelSays("Vulkane sind Berge und ");
        modelSays("Vulkane sind Berge und ");

        heard("Mhm");
        // GPT-Live has heard it, too, and writes nothing for a moment. Its voice still says the words before.
        modelSends(VOICE, 8);
        modelSays("tief unten heiß. ");

        verify(screen, never()).silence();
        verify(screen).words(Speaker.ASSISTANT, "tief unten heiß. ", false);
        verify(screen, never()).words(Speaker.ASSISTANT, "", true);
    }
}
