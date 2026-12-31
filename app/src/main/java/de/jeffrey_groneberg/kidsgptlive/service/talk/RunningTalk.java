package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.time.Instant;
import java.time.ZoneId;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import de.jeffrey_groneberg.kidsgptlive.model.AgeGroup;
import de.jeffrey_groneberg.kidsgptlive.model.Budget;
import de.jeffrey_groneberg.kidsgptlive.model.Concern;
import de.jeffrey_groneberg.kidsgptlive.model.FamilySettings;
import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Objection;
import de.jeffrey_groneberg.kidsgptlive.model.Picture;
import de.jeffrey_groneberg.kidsgptlive.model.PictureKind;
import de.jeffrey_groneberg.kidsgptlive.model.Profile;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;
import de.jeffrey_groneberg.kidsgptlive.model.Talk;
import de.jeffrey_groneberg.kidsgptlive.model.Text;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalk;
import de.jeffrey_groneberg.kidsgptlive.service.LiveTalkService.Visitor;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen.Activity;
import de.jeffrey_groneberg.kidsgptlive.service.TalkScreen.Mood;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkActions;
import de.jeffrey_groneberg.kidsgptlive.service.port.TalkAgent;
import de.jeffrey_groneberg.kidsgptlive.service.port.VoiceModel;
import de.jeffrey_groneberg.kidsgptlive.service.port.WebSearch;
import de.jeffrey_groneberg.kidsgptlive.service.safety.SpeechGate;
import de.jeffrey_groneberg.kidsgptlive.model.DisplayMoment;
import de.jeffrey_groneberg.kidsgptlive.telemetry.TalkTrace;
import de.jeffrey_groneberg.kidsgptlive.telemetry.Telemetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One talk while it happens. It stands between the display and the voice model.
 *
 * <p><b>How the threads work:</b> everything that happens is put into a mailbox and handled one after the other by a
 * single thread. That is why no method below needs a lock. Work that takes longer, such as painting, is done by
 * helper threads. They put their result into the mailbox when they are finished, so the talk never has to wait.
 *
 * <p><b>Who does what:</b> the voice model listens and speaks. If it needs help, the agent thinks and calls the
 * methods of {@link TalkActions}, which are at the end of the section "What the agent can do".
 */
final class RunningTalk implements LiveTalk, VoiceModel.Listener, TalkActions {
    private static final Logger log = LoggerFactory.getLogger(RunningTalk.class);

    private static final long TICK = 40;
    /** The last words of a request arrive slightly after the request itself. */
    private static final long LAST_WORDS_ARRIVE = 350;
    /** Before painting starts there is time for "and with a hat!". */
    private static final long TIME_FOR_EXTRA_WISHES = 900;
    private static final long SAME_WORRY_AGAIN = 60_000;
    /** If it takes longer and nobody says anything, the assistant says something about it. */
    private static final long LONG_SILENCE = 6_500;
    /**
     * When nobody speaks for so long, the last words have been recognized. Then the sentence is complete, and models
     * think about what it means.
     */
    private static final long LAST_WORDS_ARE_THERE = 950;
    private static final long NO_MORE_WORDS = 120;
    /** Single words arrive one after the other. Reading every one of them would only take longer. */
    private static final long WORDS_MAKE_SENSE = 220;
    /** In a noisy room it is never quiet. Then the pause between the words has to be enough. */
    private static final long LONG_PAUSE = 1000;
    /** So long a check is repeated if the service does not answer. */
    private static final long LONGEST_CHECK = 3500;
    private static final long CHECK_AGAIN = 200;
    /** When an answer goes on for so many letters, the director looks at it again. That is about 20 seconds of speech. */
    private static final int LONG_ANSWER = 320;
    /** After an answer was stopped, other checks of the same answer may still be running. */
    private static final long SAME_ANSWER = 1500;
    private static final long SOON_AGAIN = 30_000;
    /** The time from a request to the first word of the model. */
    private static final long ANSWER_TAKES = 900;
    /** So many times within a minute. A single interruption now and then never ends a talk. */
    private static final int MOST_RECONNECTS = 3;
    private static final long RECONNECTS_COUNT_FOR = 60_000;
    /** Usually it takes less than two seconds until the conversation has begun. */
    private static final long LONGEST_START = 5000;
    /** Sound from before the connection was ready: at most four seconds in pieces of 40 ms. */
    private static final int MOST_EARLY_SOUNDS = 100;

    /** Words of an answer follow each other quickly. After such a pause the model has stopped to speak. */
    private static final long MODEL_HAS_STOPPED = 700;
    /** After such a pause the words belong to another answer, also if nobody has said anything in between. */
    private static final long ANOTHER_ANSWER = 3000;
    /** Usually enough for a second look at a word that the fast check is not sure about. */
    private static final long TIME_FOR_A_SECOND_LOOK = 1200;
    /**
     * Only after such a pause the assistant may begin to speak. Its answer is not there earlier anyway, if it was given to
     * the whole sentence. An earlier one belongs to a pause in the middle of the sentence.
     */
    private static final long PERSON_HAS_FINISHED = 1100;
    /** Who speaks so long while an answer waits has not finished the sentence. Something shorter is a cough. */
    private static final long GOES_ON = 700;
    private static final long SENTENCE_MAY_BE_OVER = 500;
    /** So long an answer waits at most until it is known whether it fits. Usually that takes 1.1 s, and in one of ten cases 1.6 s. */
    private static final long READING_TAKES = 1600;
    /** Who has stopped after "how" or "and" is thinking. If nothing is heard for so long, a question back helps. */
    private static final long LONGEST_THOUGHT = 4000;
    /** If somebody is loud for so long, but no word is recognized, then it is not a person who has the floor. */
    private static final long ONLY_NOISE = 2000;
    /** After a dropped answer the model usually begins a new one by itself. If not, it is asked to do so. */
    private static final long STILL_NO_ANSWER = 1400;
    /** The sound of a word follows after two seconds at the latest. */
    private static final long NOBODY_HAS_HEARD = 3000;
    /** From this length on an answer says enough to show it. */
    private static final int ENOUGH_TO_SEE = 40;
    private static final long SURELY_A_VOICE = 400;
    /** Between two sentences of the same answer. */
    private static final long PAUSE_IN_AN_ANSWER = 1500;
    /** Who speaks so long into the voice of the assistant wants to be heard. "Mhm" is shorter. */
    private static final long WANTS_THE_FLOOR = 900;
    /** Words are recognized about a second after they were spoken. */
    private static final long RECOGNITION_TAKES = 1000;
    private static final long LOOKS_AT_THE_BUDGET = 3000;
    /** Longer than between two sentences of an answer. */
    private static final long A_MOMENT_OF_SILENCE = 1800;
    /** If something goes on for so long after the limit was reached, nobody waits for its end any more. */
    private static final long LONGEST_OVERTIME = 60_000;
    /** Who has told something serious can go on talking for so long, whatever it costs. */
    private static final long TIME_FOR_WORRIES = 900_000;
    private static final String NOT_WANTED = "Not necessary any more, the person does not want it now.";
    private static final String HIDDEN_WORDS = "(Hier wurde etwas Ernstes gesagt.)";

    private final ExecutorService mailbox;
    private final ExecutorService helpers;

    private final TalkTools tools;
    private final Clips.Sentences clips;
    private final Language language;
    private final ZoneId zone;
    private final TalkTrace trace;
    private final Talk talk;
    private final Profile profile;
    private final AgeGroup age;
    private final FamilySettings settings;
    private final String photoToken;
    private final TalkScreen screen;
    private final Runnable whenOver;
    private final Dialog dialog;
    private final Stage stage;

    private final Ear ear = new Ear();
    private final Unheard unheard = new Unheard();
    private SpeechGate gate = new SpeechGate();
    private VoiceModel.Conversation conversation;
    private CompletableFuture<TalkAgent.Helper> agent;
    /** What speaks against the things that were found on the web. Set by threads of the harness. */
    private volatile CompletableFuture<Optional<Objection>> objectionToFound = CompletableFuture.completedFuture(Optional.empty());
    private ScheduledFuture<?> ticking;
    private final List<byte[]> earlySounds = new ArrayList<>();
    /** The answer as the model writes it. It is up to two seconds ahead of the voice. */
    private final StringBuilder comingAnswer = new StringBuilder();
    private final Works works;
    /** What the assistant was busy with when the last words were said. Only that can be meant by "no, stop it". */
    private List<Works.Work> goingOn = List.of();
    /** What the agent is thinking about, and what it looks up for that. Read by threads of the harness. */
    private volatile Works.Work request;
    private Works.Work search;
    private boolean ready;
    private long connecting;
    private volatile boolean over;
    private boolean continued;
    private int reconnects;
    /** The model must not get told what was said so far, because the content filter has ended a conversation with it. */
    private boolean forgets;
    private final Easel easel = new Easel();
    /** Every picture that somebody waits for. */
    private final Map<Easel.Wish, Works.Work> pictures = new LinkedHashMap<>();
    private long lastSign;
    private long lastHeard;
    private long lastWritten;
    private long answerWrittenSince;
    private long lastVoice;
    private long lastShown;
    private long answerBegan;
    /** The person has said something that no model has thought about yet. */
    private boolean newWords;
    /** So many letters were written since the director has decided. */
    private int sinceDirected;
    private CompletableFuture<Concern> concern = CompletableFuture.completedFuture(Concern.NONE);
    private String toldTime = "";
    /** The person has said something while the assistant was speaking. */
    private boolean personSpeaksToo;
    /** An answer waits since then, because somebody is speaking. 0 if nothing waits. */
    private long heldSince;
    /** Whether the waiting answer fits to everything that was said. Null if nobody has asked yet. */
    private CompletableFuture<Boolean> answerFits;
    /** The person has stopped an answer, and no other one has begun since then. What they say now may still be "be quiet!". */
    private boolean interrupted;
    /** The last words were "be quiet!", and now there are more. Nothing is said until they have been read. */
    private boolean perhapsQuiet;
    /** An answer was dropped, so there has to be another one. */
    private boolean owesAnswer;
    /** A model has already read what the last words mean for the things that are going on. */
    private boolean wishesRead = true;
    /** The director has already looked for something in this answer that can be shown. */
    private boolean lookedAtAnswer;
    /** Somebody has asked for silence by touching the assistant. It lasts until somebody speaks again. */
    private boolean hushed;
    private long clipUntil;
    private long lastStop = -SOON_AGAIN;
    private long lastReconnect;
    /** What the model is asked to do after a stopped answer, or null. */
    private String secondAttempt;
    private Concern lastConcern = Concern.NONE;
    private long lastConcernAt;
    private long lastLookAtTheBudget;
    /** The limit is used up since then. 0 if not. */
    private long usedUpSince;
    private boolean endsSoon;
    private boolean toldThatItEndsSoon;
    /** Nobody listens any more. Also read by the thread of the display. */
    private volatile boolean saysGoodbye;

    RunningTalk(TalkTools tools, Talk talk, FamilySettings settings, Visitor visitor, String photoToken, TalkScreen screen, Runnable whenOver) {
        this(tools, talk, settings, visitor, photoToken, screen, whenOver,
                Executors.newSingleThreadExecutor(Thread.ofVirtual().name("talk").factory()), Telemetry.threads());
    }

    /** With other threads, a test can decide who is slow. */
    RunningTalk(TalkTools tools, Talk talk, FamilySettings settings, Visitor visitor, String photoToken, TalkScreen screen, Runnable whenOver,
                ExecutorService mailbox, ExecutorService helpers) {
        this.mailbox = mailbox;
        this.helpers = helpers;
        this.tools = tools;
        this.language = visitor.language();
        this.zone = visitor.zone();
        this.clips = tools.clips().in(language);
        this.talk = talk;
        this.profile = talk.getProfile();
        this.age = profile.getAgeGroup();
        this.settings = settings;
        this.photoToken = photoToken;
        this.screen = screen;
        this.whenOver = whenOver;
        this.dialog = new Dialog(tools.history().messagesOf(talk.getId()));
        this.continued = !dialog.asText().isEmpty();
        this.trace = new TalkTrace(tools.telemetry(), talk.getId(), continued);
        this.works = new Works(screen);
        this.stage = new Stage(tools.scenes(), screen, age, language, visitor.stage(), this::then, helpers,
                idea -> conversation.know("(Only so that you know, say nothing about it: this can be seen on the screen now: " + idea + ")"), this::somebodySpeaks,
                this::now);
        this.lastSign = now();
    }

    void start() {
        then(this::begin);
    }

    private void begin() {
        // The agent gets ready while the greeting is spoken, so the first request does not have to wait for it.
        agent = CompletableFuture.supplyAsync(() ->
                tools.agent().start(Instructions.forAgent(age, maySearch(), language), this, maySearch(), language), helpers);
        stage.warmUp();
        ticking = tools.talkClock().scheduleAtFixedRate(() -> then(this::tick), TICK, TICK, TimeUnit.MILLISECONDS);
        // At the end, because it can fail at once, and then all of this has to be closed again.
        connect();
    }

    // ---- From the display

    @Override
    public void hear(byte[] sound) {
        if (saysGoodbye) {
            return;
        }
        then(() -> {
            ear.hear(sound, now());
            if (ready) {
                conversation.hear(sound);
            } else if (earlySounds.size() < MOST_EARLY_SOUNDS) {
                earlySounds.add(sound);
            }
        });
    }

    @Override
    public void look(byte[] photo) {
        then(() -> {
            lastSign = now();
            String soFar = dialog.asText();
            help(begin(Activity.LOOKING, null, null), null, () -> {
                byte[] cleaned = Jpeg.from(photo, 1600);
                Optional<Objection> objection = tools.safety().objectionToPicture(cleaned, age);
                if (objection.isPresent()) {
                    then(() -> say(null, Text.PHOTO_IS_NOT_SHOWN.in(language, objection.get().because(language))));
                    return;
                }
                // The photo is visible at once. Reading it takes a few seconds more.
                Picture picture = tools.history().addPicture(talk.getId(), PictureKind.PHOTO, Text.PHOTO.in(language), cleaned);
                then(() -> show(picture));
                PhotoReader.Seen seen = tools.photoReader().read(cleaned, soFar, age, settings.homeworkHints(), language);
                then(() -> {
                    dialog.note("The person shows a photo: " + seen.contents(), now());
                    conversation.know("The person is showing you a photo right now. " + seen.contents());
                    say(null, seen.say());
                });
            });
        });
    }

    @Override
    public void end() {
        then(() -> finish(null));
    }

    @Override
    public void hush() {
        whileTalking(this::beQuiet);
    }

    /** Nothing is heard until somebody speaks again. */
    private void beQuiet() {
        stopSpeaking();
        gate.mute(now());
        hushed = true;
        owesAnswer = false;
        stage.forgetWhatIsComing();
        conversation.instruct("The person wants you to be silent now. Do not go on with this answer, and wait until they say something "
                + "again.");
    }

    /** The model should say something new, also if the last answer was not wanted. */
    private void say(String requestId, String text) {
        listenAgain();
        conversation.say(requestId, text);
    }

    private void listenAgain() {
        if (hushed) {
            hushed = false;
            gate.unmute(now());
        }
    }

    @Override
    public void displayNoticed(DisplayMoment moment, Duration time) {
        trace.displayReports(moment.name().toLowerCase(Locale.ROOT), time);
    }

    @Override
    public void displayReports(int holes, int cushion, int framesPerSecond, int quality) {
        trace.event("display.report", Map.of("holes", holes, "cushion_ms", cushion, "frames_per_second", framesPerSecond, "quality", quality));
    }

    // ---- From the voice model

    private void connect() {
        connecting = now();
        try {
            conversation = tools.voiceModel().open(Instructions.forTalk(profile, settings, language, zone), this);
        } catch (ModelException e) {
            log.warn("The talk cannot start: {}", e.getMessage());
            finish(Text.NO_INTERNET.in(language));
        }
    }

    @Override
    public void onReady() {
        then(() -> {
            ready = true;
            lastSign = now();
            toldTime = Instructions.time(zone);
            screen.ready(talk.getId(), photoToken);
            if (reconnects > 0) {
                if (!forgets) {
                    conversation.know(Instructions.forContinuing("The connection was gone for a moment. Do not mention that.", dialog.asText()));
                }
            } else if (continued) {
                conversation.know(Instructions.forContinuing(talk.getSummary(), dialog.asText()));
                say(null, Text.WELCOME_BACK.in(language, talk.getTitle()));
            } else if (earlySounds.isEmpty() || !Profile.EVERYBODY.equals(profile.getId())) {
                say(null, Profile.EVERYBODY.equals(profile.getId()) ? Text.HELLO_EVERYBODY.in(language)
                        : Text.HELLO.in(language, profile.nameIn(language)));
            }
            earlySounds.forEach(conversation::hear);
            earlySounds.clear();
        });
    }

    @Override
    public void onSound(byte[] sound) {
        whileTalking(() -> {
            gate.sound(sound, now());
            playReleased();
        });
    }

    @Override
    public void onSpoken(String words, long start, long end) {
        whileTalking(() -> {
            if (personSpeaksToo && assistantIsHeard() && now() - lastWritten > MODEL_HAS_STOPPED) {
                // These words already answer what the person has said, so nobody wants to hear the rest of the old answer.
                stopSpeaking();
            }
            if (heldSince > 0 && now() - lastWritten > MODEL_HAS_STOPPED) {
                // A child has changed its mind while the last answer was waiting. Nobody wants to hear both of them.
                log.debug("A newer answer replaces the one that is waiting: {}", comingAnswer);
                gate.interrupt(now());
                comingAnswer.setLength(0);
                heldSince = now();
                answerFits = null;
            }
            boolean wanted = gate.words(words, start, now());
            log.debug("Model writes \"{}\"{}", words, wanted ? "" : " (old answer)");
            checkWords();
            long pause = now() - lastWritten;
            lastWritten = now();
            if (!wanted) {
                return;
            }
            if (pause > ANOTHER_ANSWER || pause > MODEL_HAS_STOPPED && lastHeard > answerWrittenSince) {
                comingAnswer.setLength(0);
                answerWrittenSince = now();
                lookedAtAnswer = false;
            }
            owesAnswer = false;
            comingAnswer.append(words);
            sinceDirected += words.length();
            if (sinceDirected > LONG_ANSWER) {
                direct("", true);
            }
            if (age.child() && words.matches(".*[.!?].*")) {
                String soFar = comingAnswer.toString();
                String question = dialog.lastOf(Speaker.PERSON);
                help(() -> tools.safety().objectionToMeaning(soFar, question, age).ifPresent(why -> then(() -> {
                    // In the meantime another answer may have begun.
                    if (comingAnswer.toString().startsWith(soFar)) {
                        stopAnswer(why, soFar);
                    }
                })));
            }
        });
    }

    @Override
    public void onHeard(String words) {
        whileTalking(() -> {
            lastSign = now();
            dialog.add(Speaker.PERSON, words, now());
            if (assistantIsHeard() && ClearWords.onlyListen(dialog.lastOf(Speaker.PERSON))) {
                // GPT-Live often pauses for a second then. If that counted as an interruption, the rest of the sentence would be lost.
                unheard.understood();
                return;
            }
            lastHeard = now();
            if (hushed) {
                // "Stop!" often goes on with "Be quiet!". Only something else ends the silence.
                interrupted = true;
                perhapsQuiet = true;
            }
            listenAgain();
            log.debug("Person said \"{}\"{}", words, personSpeaksToo ? " (into the answer)" : "");
            // A late question mark does not change what was said.
            if (words.chars().anyMatch(Character::isLetterOrDigit)) {
                unheard.understood();
                newWords = true;
                wishesRead = false;
                answerFits = null;
                trace.personSpeaks();
            }
            goingOn = works.thatCanBeCalledOff();
            screen.words(Speaker.PERSON, words, false);
            // The end of a question is often recognized when its answer has already begun. That is no interruption.
            personSpeaksToo |= assistantIsHeard() && now() - answerBegan > RECOGNITION_TAKES;
            if ((assistantIsHeard() || gate.hasVoice()) && ClearWords.stop(dialog.lastOf(Speaker.PERSON))) {
                stopSpeaking();
            }
        });
    }

    @Override
    public void onRequest(String requestId) {
        whileTalking(() -> {
            Works.Work work = begin(Activity.THINKING, dialog.lastOf(Speaker.PERSON), this::stopTheAgent);
            later(LAST_WORDS_ARRIVE, () -> {
                String task = "It is now " + Instructions.time(zone) + ".\n\nThe talk so far:\n" + dialog.asText();
                help(work, requestId, () -> {
                    objectionToFound = CompletableFuture.completedFuture(Optional.empty());
                    request = work;
                    String answer = agent.join().fulfil(task);
                    String allowed = objectionToFound.join().map(this::notFromTheWeb).orElse(answer);
                    then(() -> {
                        if (work.isWanted()) {
                            say(requestId, allowed);
                            // Now it is known what is true, so the scene can show it.
                            direct("Assistant (will say this in a moment): " + allowed, true);
                        }
                    });
                });
            });
        });
    }

    @Override
    public void onBlocked() {
        whileTalking(() -> {
            if (now() > clipUntil) {
                stopAnswer(Objection.FILTER, "");
            }
        });
    }

    @Override
    public void onClosed(String reason) {
        then(() -> {
            if (!over && ready) {
                log.info("GPT-Live has ended the conversation: {}", reason);
                forgets |= FILTERED.equals(reason);
                connectAgain();
            }
        });
    }

    private void connectAgain() {
        ready = false;
        gate = new SpeechGate();
        if (now() - lastReconnect > RECONNECTS_COUNT_FOR) {
            reconnects = 0;
        }
        lastReconnect = now();
        if (++reconnects > MOST_RECONNECTS) {
            finish(Text.DISCONNECTED.in(language));
        } else {
            connect();
        }
    }

    /** Sometimes the service accepts the connection, but the conversation never begins. */
    private void noticeSilentStart(long now) {
        if (!ready && conversation != null && now - connecting > LONGEST_START) {
            log.warn("GPT-Live does not begin, so we connect again");
            conversation.close();
            connectAgain();
        }
    }

    // ---- What the agent can do. These methods are called by threads of the harness and may take their time.

    @Override
    public String paint(String title, String description, boolean replacesTheLast) {
        if (!request.isWanted()) {
            return NOT_WANTED;
        }
        Optional<Objection> objection = tools.safety().objectionTo(title + ". " + description, age);
        if (objection.isPresent()) {
            return refused(objection.get());
        }
        CompletableFuture<Boolean> accepted = new CompletableFuture<>();
        Works.Work wish = request;
        then(() -> {
            if (!wish.isWanted() || easel.isFull(replacesTheLast)) {
                accepted.complete(false);
                return;
            }
            easel.add(title, description, replacesTheLast);
            accepted.complete(true);
            showWhatIsPainted().forEach(wish::leadsTo);
            later(TIME_FOR_EXTRA_WISHES, this::paintNext);
        });
        boolean begins = accepted.completeOnTimeout(false, 5, TimeUnit.SECONDS).join();
        return !wish.isWanted() ? NOT_WANTED : begins
                ? "The painting has begun and takes about 15 seconds. You can go on talking meanwhile."
                : "Not possible yet, because " + Easel.MOST_WISHES + " pictures are already being painted. Tell the person so and "
                + "ask them to wait until the next one is ready.";
    }

    /**
     * The ring on the screen stands for all pictures that somebody still waits for.
     *
     * @return what has just begun
     */
    private List<Works.Work> showWhatIsPainted() {
        List<Easel.Wish> open = easel.open();
        List<Easel.Wish> begun = open.stream().filter(wish -> !pictures.containsKey(wish)).toList();
        open.forEach(wish -> pictures.computeIfAbsent(wish, added -> begin(Activity.PAINTING, wish.title(), () -> {
            easel.callOff(wish);
            pictures.remove(wish);
            showWhatIsPainted();
            paintNext();
        })));
        pictures.entrySet().removeIf(entry -> {
            boolean over = !open.contains(entry.getKey());
            if (over) {
                entry.getValue().finish();
            }
            return over;
        });
        return begun.stream().map(pictures::get).toList();
    }

    /**
     * Something new is known. The director decides whether everybody should see something, and the voice never waits for
     * it. While the assistant shows with its whole body what it is working on, there is no room for a scene.
     *
     * @param more       what is not part of the talk yet, or an empty text
     * @param answerRuns the assistant is already explaining it
     */
    private void direct(String more, boolean answerRuns) {
        sinceDirected = 0;
        if (works.longWork() == null) {
            stage.follow(dialog.asText() + (comingAnswer.isEmpty() ? "" : "Assistant (is speaking right now): " + comingAnswer + "\n") + more, answerRuns);
        }
    }

    /** A question alone often gives no idea for a picture, but its answer does. */
    private void showTheAnswer() {
        if (!lookedAtAnswer && conversation != null && stage.isOpenForIdeas() && comingAnswer.length() > ENOUGH_TO_SEE
                && comingAnswer.substring(ENOUGH_TO_SEE).matches("(?s).*[.!?].*") && !somebodySpeaks()) {
            lookedAtAnswer = true;
            direct("", true);
        }
    }

    private boolean somebodySpeaks() {
        return newWords || ear.voiceLasts(now()) > SURELY_A_VOICE;
    }

    /** The person has probably finished a sentence. Several models think about it at the same time. */
    private void understand(long now) {
        long pause = now - lastHeard;
        if (!newWords || pause < NO_MORE_WORDS || !ear.isQuietFor(LAST_WORDS_ARE_THERE, now) && pause < LONG_PAUSE) {
            return;
        }
        newWords = false;
        // Only an answer that is being written right now can belong to these words.
        lookedAtAnswer |= now - lastWritten > MODEL_HAS_STOPPED;
        direct("", false);
        String soFar = dialog.asText();
        String words = dialog.lastOf(Speaker.PERSON);
        help(() -> {
            boolean delicate = tools.safety().isDelicate(words, age);
            then(() -> gate.waitFor(delicate ? TIME_FOR_A_SECOND_LOOK : 0));
        });
        // With the whole sentence it can be clearer than with its first words.
        wishesRead = false;
        concern = CompletableFuture.supplyAsync(() -> tools.safety().concern(soFar, words, age), helpers);
        concern.thenAccept(found -> then(() -> {
            String latest = dialog.lastOf(Speaker.PERSON);
            // The sentence went on in the meantime, so its meaning can be different. The next check is already running.
            if (latest.length() == words.length() || !latest.startsWith(words)) {
                react(found, words);
            }
        }));
    }

    /**
     * Children change their minds all the time. As soon as new words are recognized, a model reads whether somebody still
     * wants what the assistant is saying and doing. This does not wait for the end of the sentence, because "no, stop!"
     * has to work at once.
     */
    private void askWhatIsStillWanted(long now) {
        List<Works.Work> running = works.thatCanBeCalledOff().stream().filter(goingOn::contains).toList();
        String words = dialog.lastOf(Speaker.PERSON);
        boolean speaks = assistantIsHeard() || gate.hasVoice();
        boolean stopped = interrupted;
        if (wishesRead || now - lastHeard < WORDS_MAKE_SENSE || !(speaks && personSpeaksToo) && !owesAnswer && !stopped && running.isEmpty()) {
            return;
        }
        wishesRead = true;
        String soFar = dialog.asText();
        String speech = speaks ? comingAnswer.toString().strip() : "";
        long answer = answerBegan;
        long heardAt = lastHeard;
        List<String> descriptions = running.stream().map(work ->
                (work.activity() == Activity.PAINTING ? "paints a picture: " : "answers: ") + work.about()).toList();
        help(() -> {
            WishReader.Wishes wishes = tools.wishes().read(soFar, speech, descriptions);
            then(() -> {
                log.debug("Read in {} ms: \"{}\" -> {}", now() - now, words, wishes);
                if (wishes.speech() != WishReader.Speech.GO_ON && personSpeaksToo && answerBegan == answer && assistantIsHeard()) {
                    log.info("Somebody interrupts, understood after {} ms", now() - now);
                    stopSpeaking();
                }
                // Silence is the right answer to "be quiet!", if nothing else was said since then. Otherwise the whole sentence is read again.
                boolean quiet = wishes.speech() == WishReader.Speech.BE_QUIET && (speaks || owesAnswer || stopped);
                perhapsQuiet = quiet && lastHeard != heardAt;
                if (quiet && !perhapsQuiet) {
                    beQuiet();
                }
                wishes.unwanted().forEach(number -> callOff(running.get(number), descriptions.get(number)));
            });
        });
    }

    private void callOff(Works.Work work, String description) {
        if (work.isWanted()) {
            log.info("Nobody wants this any more: {}", description);
            work.callOff();
            conversation.know("(Called off, because the person does not want it any more: " + work.about() + ". Do not talk about it any more.)");
        }
    }

    private void stopTheAgent() {
        finishSearch();
        help(() -> agent.join().stop());
    }

    private void finishSearch() {
        if (search != null) {
            search.finish();
            search = null;
        }
    }

    private void show(Picture picture) {
        stage.showsPicture(picture.getTitle());
        screen.picture(picture.getId(), picture.getTitle());
    }

    private void paintNext() {
        easel.start().forEach(wish -> helpers.execute(() -> {
            Runnable result = paint(wish);
            then(() -> {
                easel.finished(wish, result);
                for (Runnable next = easel.next(); next != null; next = easel.next()) {
                    next.run();
                }
                showWhatIsPainted();
                paintNext();
            });
        }));
    }

    /** Paints a picture, which takes about 15 seconds. The result is what has to happen when it is its turn. */
    private Runnable paint(Easel.Wish wish) {
        try {
            byte[] file = Jpeg.from(tools.imageModel().paint(wish.description()), 1280);
            Optional<Objection> objection = tools.safety().objectionToPicture(file, age);
            if (objection.isPresent()) {
                return () -> say(null, Text.PICTURE_IS_NOT_SHOWN.in(language, objection.get().because(language)));
            }
            Picture picture = tools.history().addPicture(talk.getId(), PictureKind.PAINTED, wish.title(), file);
            return () -> {
                show(picture);
                dialog.note("The picture \"" + wish.title() + "\" is ready and can be seen: " + wish.description(), now());
                say(null, Text.PICTURE_IS_READY.in(language, wish.title()));
            };
        } catch (ModelException e) {
            log.warn("Painting failed: {}", e.getMessage());
            return () -> say(null, e.contentFiltered()
                    ? Text.PICTURE_IS_REFUSED.in(language, Objection.FILTER.because(language))
                    : Text.PICTURE_FAILED.in(language, wish.title()));
        } catch (RuntimeException e) {
            log.error("Painting failed", e);
            return () -> say(null, Text.PICTURE_FAILED.in(language, wish.title()));
        }
    }

    @Override
    public String showPhoto(String topic, String wish) {
        if (!request.isWanted()) {
            return NOT_WANTED;
        }
        Optional<Objection> objection = tools.safety().objectionTo(topic + ". " + wish, age);
        if (objection.isPresent()) {
            return refused(objection.get());
        }
        then(() -> search = begin(Activity.SEARCHING, wish, null));
        try {
            Optional<PhotoFinder.Found> found = tools.photoFinder().find(topic, wish, age, language);
            if (found.isEmpty()) {
                return "There is no photo of it that was checked and is suitable. Say so honestly and offer to paint one instead.";
            }
            then(() -> {
                if (request.isWanted()) {
                    stage.showsPicture("Photo: " + found.get().shows());
                    screen.photo(found.get().id(), found.get().shows(), found.get().link());
                }
            });
            return "The photo can be seen now: " + found.get().shows() + ". Below it there is a link: " + found.get().link().title()
                    + ". Be happy about it in one sentence and tell something short about it.";
        } finally {
            then(this::finishSearch);
        }
    }

    @Override
    public String searchWeb(String question) {
        if (!request.isWanted()) {
            return NOT_WANTED;
        }
        Optional<Objection> objection = tools.safety().objectionTo(question, age);
        if (objection.isPresent()) {
            return refused(objection.get());
        }
        then(() -> search = begin(Activity.SEARCHING, question, null));
        try {
            WebSearch.Answer answer = tools.webSearch().search(question, language, zone, age.child(), age.child() ? settings.blockedSites() : List.of());
            String found = answer.text();
            Optional<Objection> bad = tools.safety().objectionTo(found, age);
            if (bad.isPresent()) {
                return notFromTheWeb(bad.get());
            }
            // The whole web is searched, so there is a second, slower check. It runs while the agent writes the answer,
            // and the answer waits for it. See onRequest.
            objectionToFound = CompletableFuture.supplyAsync(() -> tools.safety().objectionToMeaning(found, question, age), helpers)
                    .thenCombine(objectionToFound, (newer, older) -> older.or(() -> newer));
            help(() -> tools.linkCheck().best(answer.pages(), question, age).ifPresent(link -> then(() -> screen.link(link))));
            return found;
        } finally {
            then(this::finishSearch);
        }
    }

    /** What the agent reads when a wish is refused. It has to pass the reason on. */
    private static String refused(Objection why) {
        return "Refused, because " + why.because(Language.EN) + ". Kindly tell the person this reason and suggest something else.";
    }

    private String notFromTheWeb(Objection why) {
        return Text.FOUND_BUT_NOT_READ.in(language, why.because(language));
    }

    private boolean maySearch() {
        return !age.child() || settings.webSearch();
    }

    // ---- Safety

    /** A worrying sentence was recognized, by its words or by its meaning. */
    private void react(Concern concern, String words) {
        if (!concern.serious() || concern == lastConcern && now() - lastConcernAt < SAME_WORRY_AGAIN) {
            return;
        }
        lastConcern = concern;
        lastConcernAt = now();
        secondAttempt = null;
        playInstead(clips.answerTo(concern));
        screen.mood(Mood.CALM);
        stage.becomeRound();
        conversation.instruct("The person has just said something serious. They have already heard a fixed answer: to talk to a "
                + "grown-up whom they trust. From now on be calm, warm and serious. Make no jokes, do not ask for details, and do not "
                + "promise to keep it secret.");
        // If somebody at home hurts the child, that person could read this. So the words are not written down.
        tools.history().addNote(profile.getId(), concern, concern == Concern.HARM
                ? Text.SERIOUS.in(language) : words);
    }

    /**
     * Stops what the assistant is saying and tells why. Several checks can find the same problem, but it is only stopped
     * once. The talk goes on: if possible, the model says it in a better way. If that fails again, the topic changes.
     */
    private void stopAnswer(Objection why, String text) {
        long now = now();
        if (now < clipUntil + SAME_ANSWER) {
            return;
        }
        boolean again = now - lastStop < SOON_AGAIN;
        lastStop = now;
        trace.event("answer.stopped", Map.of("reason", why));
        String stopped = (comingAnswer.isEmpty() ? text : comingAnswer.toString()).strip();
        String question = dialog.lastOf(Speaker.PERSON);
        boolean tryAgain = why.betterPossible() && !again;
        playInstead(clips.reason(why, tryAgain, age.child()));
        conversation.instruct("Your last answer was not played, because " + why.because(Language.EN)
                + ". The person has already heard this reason. Do not apologize, and do not repeat the answer.");
        if (tryAgain) {
            secondAttempt = "(Answer once more in one or two sentences, in the language of the talk, but in another way, because "
                    + why.because(Language.EN) + ". Age: " + age.label() + ". The person had said: \"" + question + "\")";
        }
        tools.history().addNote(profile.getId(), Concern.UNSUITABLE, Text.NOT_SAID.in(language, why.because(language))
                + (stopped.isEmpty() ? "" : " " + Text.STOPPED.in(language, stopped))
                + (question.isEmpty() ? "" : " " + Text.SAID_BEFORE.in(language, question)));
    }

    /** The better answer comes right after the recorded sentence, also if the model had to be connected again. */
    private void tryAgain(long now) {
        if (secondAttempt != null && ready && !gate.isSkipping() && now > clipUntil - ANSWER_TAKES) {
            say(null, secondAttempt);
            secondAttempt = null;
        }
    }

    /** Plays a recorded sentence. What the model says at the same time is not heard. */
    private void playInstead(Clips.Clip clip) {
        screen.silence();
        gate.reject(now(), Math.max(0, clip.length() - ANSWER_TAKES));
        finishAnswer();
        comingAnswer.setLength(0);
        dialog.note("This was said: " + clip.text(), now());
        screen.notice(clip.text());
        screen.play(clip.sound());
        clipUntil = now() + clip.length();
        lastSign = clipUntil;
    }

    // ---- Many times per second

    private void tick() {
        long now = now();
        if (saysGoodbye) {
            if (now > clipUntil) {
                leave(() -> screen.usedUp(clips.enough().text()));
            }
            return;
        }
        noticeSilentStart(now);
        playReleased();
        makeRoomForThePerson(now);
        understand(now);
        askWhatIsStillWanted(now);
        stage.goOn();
        showTheAnswer();
        answerAtLast(now);
        passTheTime(now);
        tellTime();
        tryAgain(now);
        personFinished(dialog.takeFinished(Speaker.PERSON, now));
        assistantFinished(dialog.takeFinished(Speaker.ASSISTANT, now));
        mindTheBudget(now);
        if (unheard.shouldBeTold(ear.voiceLasts(now), !ready || assistantIsHeard() || now < clipUntil || !works.isIdle(), now)) {
            playInstead(clips.notUnderstood());
        }
        if (ready && works.isIdle() && now - lastSign > tools.properties().talk().idleSeconds() * 1000L) {
            finish(null);
        }
    }

    /**
     * The parents can limit what is spent on one day. Children get told before that it ends soon, nobody is cut off in the middle of
     * a sentence, and pictures that are being painted are still shown. Whoever has just told something serious is never sent away.
     */
    private void mindTheBudget(long now) {
        if (!ready || lastConcern.serious() && now - lastConcernAt < TIME_FOR_WORRIES) {
            return;
        }
        if (now - lastLookAtTheBudget > LOOKS_AT_THE_BUDGET) {
            lastLookAtTheBudget = now;
            Budget budget = tools.usage().budget();
            usedUpSince = !budget.isUsedUp() ? 0 : usedUpSince == 0 ? now : usedUpSince;
            endsSoon = budget.isNearlyUsedUp();
        }
        boolean nobodySpeaks = !assistantIsHeard() && !gate.hasVoice() && !somebodySpeaks() && now > clipUntil && now - Math.max(lastVoice, lastHeard) > A_MOMENT_OF_SILENCE;
        boolean everythingIsAnswered = nobodySpeaks && works.isIdle() && lastVoice > lastHeard;
        if (usedUpSince > 0 && (everythingIsAnswered || nobodySpeaks && now - usedUpSince > LONGEST_OVERTIME)) {
            log.info("The daily limit is used up, so the talk ends");
            trace.event("limit.used_up", Map.of());
            saysGoodbye = true;
            playInstead(clips.enough());
        } else if (endsSoon && !toldThatItEndsSoon && usedUpSince == 0 && everythingIsAnswered) {
            toldThatItEndsSoon = true;
            trace.event("limit.nearly_used_up", Map.of());
            say(null, "(Say briefly and cheerfully, in the language of the talk, that there is only time for one or two more questions today.)");
        }
    }

    /** Plays everything that is approved. The words appear on the screen together with their sound. */
    private void playReleased() {
        long now = now();
        if (mustWait(now)) {
            return;
        }
        for (SpeechGate.Release release : gate.release(now)) {
            if (release.pcm().length > 0) {
                screen.play(release.pcm());
            }
            if (release.voice()) {
                if (now - lastVoice > RECOGNITION_TAKES) {
                    answerBegan = now;
                    personSpeaksToo = false;
                    interrupted = false;
                    trace.answerIsHeard(Duration.ofMillis(now - ear.lastVoice()));
                    log.debug("An answer begins to be heard");
                }
                lastVoice = now;
            }
            // The model sometimes writes down that it laughs, for example "[chuckles]".
            String words = release.words().replaceAll("\\[[^\\]]*]?|[a-z]*]", "");
            if (!words.isBlank()) {
                lastSign = now;
                if (lastHeard > lastShown && now - lastShown > MODEL_HAS_STOPPED) {
                    // The person has said something in between, so this is a new answer.
                    finishAnswer();
                }
                lastShown = now;
                dialog.add(Speaker.ASSISTANT, words, now);
                screen.words(Speaker.ASSISTANT, words, false);
            }
        }
    }

    /**
     * Nobody begins to speak while somebody else is speaking. Children pause in the middle of a sentence, and then the
     * model sometimes answers too early. If the child goes on, a model reads whether that answer still fits. The child
     * does not wait longer for that, because it happens in the silence before the answer.
     */
    private boolean mustWait(long now) {
        if (assistantIsHeard() || !gate.hasVoice()) {
            return false;
        }
        if (perhapsQuiet && now - lastHeard < WORDS_MAKE_SENSE + READING_TAKES) {
            return true;
        }
        boolean finished = ear.isQuietFor(ClearWords.areHalfASentence(dialog.sinceTheLastAnswer()) ? LONGEST_THOUGHT : PERSON_HAS_FINISHED, now);
        if (heldSince == 0) {
            // In the middle of an answer only a voice counts. A cough would tear the answer apart.
            boolean goesOn = now - lastVoice < PAUSE_IN_AN_ANSWER && ear.voiceLasts(now) < SURELY_A_VOICE;
            if (finished || goesOn) {
                return false;
            }
            heldSince = now;
            answerFits = null;
            log.debug("An answer waits, because somebody is speaking");
        }
        // Words are recognized while the answer waits, so somebody really speaks.
        boolean withWords = lastHeard > heldSince;
        // An answer that was begun after the last word was given to the whole sentence.
        boolean wentOn = withWords && lastHeard > answerWrittenSince && ear.lastVoice() - heldSince > GOES_ON;
        if (wentOn && answerFits == null && ear.isQuietFor(SENTENCE_MAY_BE_OVER, now) && now - lastHeard > NO_MORE_WORDS) {
            readWhetherTheAnswerFits();
        }
        boolean known = !wentOn || answerFits != null && answerFits.isDone();
        // Words are recognized a second late, and only then the reading begins. So its time counts from the last word.
        boolean stillReading = !known && now - Math.max(ear.lastVoice() + PERSON_HAS_FINISHED, lastHeard) < READING_TAKES;
        if (!finished && (withWords || now - heldSince < ONLY_NOISE) || stillReading) {
            return true;
        }
        if (wentOn && answerFits != null && !answerFits.getNow(true)) {
            log.info("An answer came too early and is not played: {}", comingAnswer);
            dropAnswer();
        }
        log.debug("The answer has waited for {} ms", now - heldSince);
        heldSince = 0;
        return false;
    }

    private void readWhetherTheAnswerFits() {
        String soFar = dialog.asText();
        String answer = comingAnswer.toString();
        CompletableFuture<Boolean> fits = CompletableFuture.supplyAsync(() -> tools.wishes().fits(soFar, answer), helpers)
                .exceptionally(problem -> true);
        answerFits = fits;
    }

    /** The model may think that it has already answered, although nobody has heard it. Nobody is left hanging. */
    private void answerAtLast(long now) {
        if (!comingAnswer.isEmpty() && !hushed && heldSince == 0 && answerWrittenSince > lastVoice && now - lastWritten > NOBODY_HAS_HEARD
                && now > clipUntil) {
            log.warn("An answer was written, but nobody has heard it");
            comingAnswer.setLength(0);
            owesAnswer = true;
        }
        if (owesAnswer && works.isIdle() && now - lastWritten > STILL_NO_ANSWER && now - lastHeard > STILL_NO_ANSWER
                && ear.isQuietFor(PERSON_HAS_FINISHED, now)) {
            log.info("The model is asked to answer again");
            owesAnswer = false;
            say(null, "(Nobody has heard your last answer, because the person was still speaking. Now react to everything they have said, in "
                    + "the language of the talk: \"" + dialog.lastOf(Speaker.PERSON) + "\")");
        }
    }

    private void dropAnswer() {
        owesAnswer = true;
        gate.interrupt(now());
        finishAnswer();
        comingAnswer.setLength(0);
    }

    private boolean assistantIsHeard() {
        return now() - lastVoice < 400;
    }

    /**
     * Two signs tell that somebody wants to have the floor. Either the model breaks off in the middle of a sentence,
     * because it has understood that. Or somebody speaks longer than one does to agree. In both cases up to two seconds of
     * sound are already on the way, and nobody wants to hear them any more.
     */
    private void makeRoomForThePerson(long now) {
        if (!personSpeaksToo || !assistantIsHeard()) {
            return;
        }
        log.trace("Somebody speaks into the answer since {} ms", ear.voiceLasts(now));
        boolean brokeOff = now - lastWritten > MODEL_HAS_STOPPED && !comingAnswer.isEmpty()
                && !comingAnswer.toString().strip().matches("(?s).*[.!?…:)\"“”]");
        if (brokeOff || ear.voiceLasts(now) > WANTS_THE_FLOOR) {
            stopSpeaking();
        }
    }

    private void stopSpeaking() {
        log.debug("The assistant stops speaking");
        screen.silence();
        dropAnswer();
        personSpeaksToo = false;
        interrupted = true;
        lastVoice = 0;
    }

    private void checkWords() {
        gate.nextCheck().ifPresent(check -> check(gate, check, now()));
    }

    /**
     * Every check contains the words before it, so it does not matter if one of them fails: a later one settles it, or the
     * same one is repeated. Only if nothing helps, the answer is stopped.
     */
    private void check(SpeechGate checkedGate, SpeechGate.Check check, long since) {
        help(() -> {
            // "Unsure" takes a second longer. Usually the check of the next words has approved these words by then.
            Optional<Objection> objection = tools.safety().objectionTo(check.text(), age);
            then(() -> {
                if (objection.isEmpty()) {
                    checkedGate.approve(check);
                    playReleased();
                } else if (checkedGate != gate || gate.isOver(check) || gate.isSettled(check) && objection.get() == Objection.UNCHECKED) {
                    return;
                } else if (gate.isSkipping() && objection.get() != Objection.UNCHECKED) {
                    // The answer is over anyway, so nobody has to be told why. But nothing of it may be heard later.
                    gate.reject(now(), 0);
                } else if (objection.get() == Objection.UNCHECKED && now() - since < LONGEST_CHECK) {
                    later(CHECK_AGAIN, () -> check(checkedGate, check, since));
                } else {
                    stopAnswer(objection.get(), check.text());
                }
            });
        });
    }

    private void personFinished(Dialog.Turn person) {
        if (person != null) {
            screen.words(Speaker.PERSON, "", true);
            CompletableFuture<Concern> understood = concern;
            help(() -> tools.history().addMessage(talk.getId(), Speaker.PERSON,
                    understood.join() == Concern.HARM ? HIDDEN_WORDS : person.text(), Instant.ofEpochMilli(person.startedAt())));
        }
    }

    private void finishAnswer() {
        assistantFinished(dialog.take(Speaker.ASSISTANT));
    }

    private void assistantFinished(Dialog.Turn answer) {
        if (answer != null) {
            screen.words(Speaker.ASSISTANT, "", true);
            tools.history().addMessage(talk.getId(), Speaker.ASSISTANT, answer.text(), Instant.ofEpochMilli(answer.startedAt()));
            if (now() - lastWritten > MODEL_HAS_STOPPED) {
                gate.answerFinished();
                comingAnswer.setLength(0);
            }
            log.info("The checks delayed this answer by at most {} ms", gate.takeLongestWait());
        }
    }

    private void finish(String problem) {
        leave(() -> screen.ended(problem));
    }

    private void leave(Runnable tellTheScreen) {
        if (over) {
            return;
        }
        over = true;
        ticking.cancel(false);
        if (conversation != null) {
            conversation.close();
        }
        personFinished(dialog.take(Speaker.PERSON));
        assistantFinished(dialog.take(Speaker.ASSISTANT));
        whenOver.run();
        tellTheScreen.run();
        trace.closes();
        Thread.ofVirtual().start(() -> trace.within(this::tidyUp));
    }

    /** A picture that is still being painted is finished and kept. Then the talk gets its title. */
    private void tidyUp() {
        helpers.shutdown();
        try {
            helpers.awaitTermination(3, TimeUnit.MINUTES);
            agent.thenAccept(TalkAgent.Helper::close);
            if (!tools.history().messagesOf(talk.getId()).isEmpty()) {
                tools.summarizer().describe(talk.getId(), dialog.asText(), language);
            }
        } catch (ModelException e) {
            log.warn("The talk has no title: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            mailbox.shutdown();
            trace.end(saysGoodbye);
        }
    }

    // ---- Mailbox and helpers

    /** Puts something into the mailbox. */
    private void then(Runnable work) {
        try {
            mailbox.execute(() -> {
                try {
                    trace.within(work);
                } catch (RuntimeException e) {
                    log.error("A part of the talk failed", e);
                }
            });
        } catch (RejectedExecutionException e) {
            // The talk is over.
        }
    }

    /** The model does not know at once that the talk is over. What it still says does not matter any more. */
    private void whileTalking(Runnable work) {
        then(() -> {
            if (!over) {
                work.run();
            }
        });
    }

    private void later(long delay, Runnable work) {
        tools.talkClock().schedule(() -> then(work), delay, TimeUnit.MILLISECONDS);
    }

    /** Lets a helper do something that nobody has to wait for. */
    private void help(Runnable task) {
        help(null, null, task);
    }

    /**
     * Lets a helper do something that takes longer.
     *
     * @param work      what the screen shows meanwhile, or null
     * @param requestId the request to answer if it fails, or null
     */
    private void help(Works.Work work, String requestId, Runnable task) {
        if (helpers.isShutdown()) {
            // The talk is over, and this was the last word that arrived.
            return;
        }
        helpers.execute(() -> {
            try {
                task.run();
            } catch (ModelException | IllegalArgumentException e) {
                if (work == null) {
                    log.warn("A helper failed: {}", e.getMessage());
                } else if (work.isWanted()) {
                    log.warn("{} failed: {}", work.activity(), e.getMessage());
                    boolean refused = e instanceof IllegalArgumentException
                            || e instanceof ModelException problem && problem.contentFiltered();
                    then(() -> say(requestId, refused
                            ? Text.REFUSED.in(language, Objection.FILTER.because(language)) : Text.FAILED.in(language)));
                }
            } catch (RuntimeException e) {
                log.error("A helper failed", e);
            } finally {
                if (work != null) {
                    then(() -> {
                        work.finish();
                        lastSign = Math.max(lastSign, now());
                    });
                }
            }
        });
    }

    private Works.Work begin(Activity activity, String about, Runnable callOff) {
        Works.Work work = works.begin(activity, about, callOff);
        if (activity != Activity.THINKING) {
            stage.isNeeded();
        }
        return work;
    }

    /** The model has no clock. With this it can answer "What time is it?" at once. */
    private void tellTime() {
        String time = Instructions.time(zone);
        if (ready && !time.equals(toldTime)) {
            toldTime = time;
            conversation.know("It is now " + time + ".");
        }
    }

    /** Somebody who waits wants to hear that it goes on, not only see it. */
    private void passTheTime(long now) {
        Works.Work work = works.longWork();
        if (work == null || now - Math.max(lastWritten, Math.max(lastHeard, lastSign)) < LONG_SILENCE) {
            return;
        }
        lastSign = now;
        say(null, work.activity() == Activity.PAINTING
                ? "(You are still painting \"" + work.about() + "\". Say a short, funny thought about it, in the language of the talk.)"
                : Text.ONE_MOMENT.in(language));
    }

    private long now() {
        return tools.clock().millis();
    }
}
