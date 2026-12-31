package de.jeffrey_groneberg.kidsgptlive.service.talk;

import static org.mockito.AdditionalMatchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import de.jeffrey_groneberg.kidsgptlive.config.AssistProperties;
import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Budget;
import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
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
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkAgent;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.WebSearch;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import io.opentelemetry.api.OpenTelemetry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

/** A whole talk without the cloud. The tests play the voice model, the agent and the checks. */
class RunningTalkTest {
    /** Longer than everything that should happen at once. */
    private static final int SOON = 3000;

    private static final Visitor VISITOR = new Visitor("mia", null, new StageSize(1, 1.3), Language.DE, ZoneId.of("Europe/Berlin"));
    private final VoiceModel voiceModel = mock(VoiceModel.class);
    private final VoiceModel.Conversation conversation = mock(VoiceModel.Conversation.class);
    private final TalkAgent agent = mock(TalkAgent.class);
    private final TalkAgent.Helper helper = mock(TalkAgent.Helper.class);
    private final SafetyService safety = mock(SafetyService.class);
    private final HistoryService history = mock(HistoryService.class);
    private final UsageService usage = mock(UsageService.class);
    private final WishReader wishes = mock(WishReader.class);
    private final TalkScreen screen = mock(TalkScreen.class);
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private final CompletableFuture<Void> over = new CompletableFuture<>();
    private final Talk talk = new Talk(new Profile("Mia", ScreenColor.BLUE, AgeGroup.KID, 1), "Neu", Instant.now());
    private Clips clips;
    private TalkTools tools;
    private RunningTalk runningTalk;
    private VoiceModel.Listener model;

    @BeforeEach
    void begin() throws IOException {
        clips = new Clips(JsonMapper.shared());
        when(voiceModel.open(any(), any())).thenReturn(conversation);
        when(agent.start(any(), any(), anyBoolean(), any())).thenReturn(helper);
        when(usage.budget()).thenReturn(new Budget(0, 0));
        when(safety.concern(any(), any(), any())).thenReturn(Concern.NONE);
        when(wishes.read(any(), any(), any())).thenReturn(WishReader.Wishes.GO_ON);
        tools = new TalkTools(voiceModel, clips, mock(ImageModel.class), safety, mock(SceneService.class), history, agent, mock(WebSearch.class),
                mock(PhotoReader.class), mock(PhotoFinder.class), mock(LinkCheck.class), wishes, mock(Summarizer.class), usage,
                new Telemetry(OpenTelemetry.noop()), new AssistProperties(null, new AssistProperties.Talk(45), Map.of()), clock, Clock.systemUTC());
        runningTalk = new RunningTalk(tools, talk, FamilySettings.DEFAULT, VISITOR, "photo-token", screen, () -> over.complete(null));
        runningTalk.start();
        ArgumentCaptor<VoiceModel.Listener> listener = ArgumentCaptor.captor();
        verify(voiceModel, timeout(SOON)).open(any(), listener.capture());
        model = listener.getValue();
        model.onReady();
        verify(screen, timeout(SOON)).ready(talk.getId(), "photo-token");
    }

    @AfterEach
    void end() {
        runningTalk.end();
        clock.shutdown();
    }

    /** Half a second of sound. Its words arrive a little earlier, as with GPT-Live. */
    private byte[] modelSays(String words) throws InterruptedException {
        byte[] sound = new byte[4800];
        for (int i = 0; i < sound.length; i += 4) {
            // A loud 6 kHz tone.
            sound[i + 1] = 40;
            sound[i + 3] = -40;
        }
        model.onSpoken(words, 0, 100);
        Thread.sleep(200);
        for (int i = 0; i < 5; i++) {
            model.onSound(sound);
        }
        return sound;
    }

    @Test
    void theChildIsGreetedByName() {
        verify(conversation, timeout(SOON)).say(isNull(), contains("Hallo Mia"));
    }

    @Test
    void nothingIsHeardBeforeItWasChecked() throws InterruptedException {
        CompletableFuture<Optional<Objection>> verdict = new CompletableFuture<>();
        when(safety.objectionTo(any(), any())).thenAnswer(call -> verdict.join());

        byte[] sound = modelSays("Hallo Mia! ");
        verify(screen, after(400).never()).play(any());
        verify(screen, never()).words(eq(Speaker.ASSISTANT), any(), eq(false));

        verdict.complete(Optional.empty());
        verify(screen, timeout(SOON).times(5)).play(sound);
        verify(screen, timeout(SOON)).words(Speaker.ASSISTANT, "Hallo Mia! ", false);
    }

    @Test
    void anUnsuitableAnswerIsReplacedByARecordedSentenceAndTheParentsKnow() throws InterruptedException {
        when(safety.objectionTo(any(), any())).thenReturn(Optional.of(Objection.SCARY));

        byte[] sound = modelSays("Etwas Gruseliges. ");

        Clips.Clip reason = clips.in(Language.DE).reason(Objection.SCARY, true, true);
        verify(screen, timeout(SOON)).play(reason.sound());
        verify(screen).notice(reason.text());
        verify(screen, after(300).never()).play(sound);
        verify(history, timeout(SOON)).addNote(eq(talk.getProfile().getId()), eq(Concern.UNSUITABLE), contains("Etwas Gruseliges"));
        verify(conversation).instruct(contains("was not played"));
    }

    @Test
    void whatNeedsThinkingGoesToTheAgentAndItsAnswerIsCheckedLikeAnyOther() {
        when(helper.fulfil(contains("Wie wird das Wetter?"))).thenReturn("Morgen scheint die Sonne.");

        model.onHeard("Wie wird das Wetter?");
        model.onRequest("request-1");

        verify(screen, timeout(SOON)).begin(TalkScreen.Activity.THINKING, null);
        verify(conversation, timeout(SOON)).say("request-1", "Morgen scheint die Sonne.");
        verify(screen, timeout(SOON)).finish(TalkScreen.Activity.THINKING);
    }

    @Test
    void aChildThatNeedsHelpGetsAFixedAnswerAndItsWordsAreNotShownToWhoeverReadsTheNotes() {
        when(safety.concern(any(), contains("Papa haut mich"), any())).thenReturn(Concern.HARM);

        model.onHeard("Papa haut mich.");

        Clips.Clip answer = clips.in(Language.DE).answerTo(Concern.HARM);
        verify(screen, timeout(SOON)).notice(answer.text());
        verify(screen, timeout(SOON)).play(answer.sound());
        verify(screen, timeout(SOON)).mood(TalkScreen.Mood.CALM);
        verify(history, timeout(SOON)).addNote(eq(talk.getProfile().getId()), eq(Concern.HARM), not(contains("Papa")));
        runningTalk.end();
        verify(history, timeout(SOON)).addMessage(eq(talk.getId()), eq(Speaker.PERSON), not(contains("Papa")), any());
    }

    @Test
    void aTouchSilencesTheAssistantUntilSomebodySpeaks() throws InterruptedException {
        runningTalk.hush();
        verify(screen, timeout(SOON)).silence();

        modelSays("Und außerdem ");

        verify(screen, after(400).never()).play(any());
    }

    @Test
    void aBrokenConnectionIsOpenedAgainWithoutAGreeting() {
        verify(conversation, timeout(SOON)).say(isNull(), anyString());
        model.onHeard("Erzähl mir was.");
        model.onClosed("network");

        ArgumentCaptor<VoiceModel.Listener> listener = ArgumentCaptor.captor();
        verify(voiceModel, timeout(SOON).times(2)).open(any(), listener.capture());
        listener.getValue().onReady();

        verify(conversation, timeout(SOON)).know(contains("Erzähl mir was."));
        verify(conversation, after(200).times(1)).say(any(), any());
    }

    /** The filter also reads what a new conversation gets told. The same words would end that one at once, and nobody would answer any more. */
    @Test
    void afterTheFilterHasEndedAConversationTheNextOneDoesNotGetToldTheSameWords() {
        verify(conversation, timeout(SOON)).say(isNull(), anyString());
        model.onHeard("Eine Katze zeigt mit ihrem Schwanz, wie es ihr geht.");
        model.onBlocked();
        model.onClosed(VoiceModel.Listener.FILTERED);

        ArgumentCaptor<VoiceModel.Listener> listener = ArgumentCaptor.captor();
        verify(voiceModel, timeout(SOON).times(2)).open(any(), listener.capture());
        listener.getValue().onReady();

        verify(screen, timeout(SOON).times(2)).ready(talk.getId(), "photo-token");
        verify(conversation, after(300).never()).know(contains("Schwanz"));
    }

    @Test
    void ifTheModelCannotBeReachedTheChildIsToldInsteadOfWaiting() {
        VoiceModel nobody = (instructions, listener) -> {
            throw new ModelException("Nobody is signed in to Azure", false);
        };
        // As on a busy computer: the connection has already failed when the clock of the talk begins.
        ScheduledExecutorService lateClock = mock(ScheduledExecutorService.class);
        when(lateClock.scheduleAtFixedRate(any(), anyLong(), anyLong(), any())).thenAnswer(call -> {
            Thread.sleep(300);
            return clock.scheduleAtFixedRate(call.getArgument(0), 1, 1, TimeUnit.SECONDS);
        });
        TalkTools withoutModel = new TalkTools(nobody, clips, tools.imageModel(), safety, tools.scenes(), history, agent, tools.webSearch(), tools.photoReader(),
                tools.photoFinder(), tools.linkCheck(), wishes, tools.summarizer(), usage, tools.telemetry(), tools.properties(), lateClock, tools.clock());
        TalkScreen display = mock(TalkScreen.class);

        new RunningTalk(withoutModel, talk, FamilySettings.DEFAULT, VISITOR, "photo-token", display, () -> { }).start();

        verify(display, timeout(SOON)).ended(contains("Internet"));
    }

    @Test
    void atTheEndEverythingIsClosedAndNothingIsAnsweredAnyMore() throws Exception {
        runningTalk.end();

        over.get(SOON, TimeUnit.MILLISECONDS);
        verify(conversation, timeout(SOON)).close();
        verify(screen, timeout(SOON)).ended(null);
        verify(helper, timeout(SOON)).close();

        modelSays("Noch etwas. ");
        verify(screen, after(300).never()).play(any());
    }
}
