package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import de.jeffrey_groneberg.kidsgptlive.model.Message;
import de.jeffrey_groneberg.kidsgptlive.model.Speaker;

/**
 * The talk in words. The model sends only small pieces of text and never says when somebody has finished, because
 * both can speak at the same time. This class joins the pieces and decides by the length of a pause when a turn ends.
 */
final class Dialog {
    /** Somebody has finished a sentence or a longer text. */
    record Turn(Speaker speaker, String text, long startedAt) {
    }

    private static final int REMEMBERED = 24;
    private static final int LONGEST_TEXT = 4000;
    private static final Map<Speaker, Long> PAUSE_THAT_ENDS_A_TURN = Map.of(Speaker.PERSON, 1000L, Speaker.ASSISTANT, 1600L);

    private static final class OpenTurn {
        private final StringBuilder text = new StringBuilder();
        private final long startedAt;
        private long lastWord;

        private OpenTurn(long startedAt) {
            this.startedAt = startedAt;
        }
    }

    private final List<Turn> turns = new ArrayList<>();
    private final Map<Speaker, OpenTurn> open = new EnumMap<>(Speaker.class);

    /** Starts with what was said earlier, when an old talk continues. */
    Dialog(List<Message> earlier) {
        for (Message message : earlier) {
            remember(new Turn(message.getSpeaker(), message.getText(), 0));
        }
    }

    void add(Speaker speaker, String words, long now) {
        OpenTurn turn = open.computeIfAbsent(speaker, key -> new OpenTurn(now));
        turn.text.append(words);
        turn.lastWord = now;
    }

    /** What this person is saying at the moment. */
    String current(Speaker speaker) {
        OpenTurn turn = open.get(speaker);
        return turn == null ? "" : turn.text.toString().strip();
    }

    /** What this person is saying or has said last. */
    String lastOf(Speaker speaker) {
        return !current(speaker).isEmpty() ? current(speaker) : turns.reversed().stream()
                .filter(turn -> turn.speaker() == speaker).findFirst().map(Turn::text).orElse("");
    }

    /** Everything the person has said since the assistant was heard last. Children can pause for longer than a turn lasts. */
    String sinceTheLastAnswer() {
        List<Turn> all = all();
        int first = all.size();
        while (first > 0 && all.get(first - 1).speaker() == Speaker.PERSON) {
            first--;
        }
        return all.subList(first, all.size()).stream().map(Turn::text).collect(Collectors.joining(" "));
    }

    /** The turn of this speaker, if there was a long enough pause after the last word. Otherwise null. */
    Turn takeFinished(Speaker speaker, long now) {
        OpenTurn turn = open.get(speaker);
        return turn != null && now - turn.lastWord >= PAUSE_THAT_ENDS_A_TURN.get(speaker) ? take(speaker) : null;
    }

    /** The turn of this speaker without waiting for a pause, or null if nothing was said. */
    Turn take(Speaker speaker) {
        String text = current(speaker);
        OpenTurn taken = open.remove(speaker);
        if (text.isEmpty()) {
            return null;
        }
        Turn turn = new Turn(speaker, text, taken.startedAt);
        remember(turn);
        return turn;
    }

    /** Adds something that happened, for example that a picture was shown. */
    void note(String event, long now) {
        remember(new Turn(Speaker.ASSISTANT, "(" + event + ")", now));
    }

    /** The longer turn often ends later although it began first. So the beginning decides about the order. */
    private void remember(Turn turn) {
        turns.add(turn);
        turns.sort(Comparator.comparingLong(Turn::startedAt));
        if (turns.size() > REMEMBERED) {
            turns.removeFirst();
        }
    }

    /** Including what is just being said. */
    private List<Turn> all() {
        List<Turn> all = new ArrayList<>(turns);
        open.forEach((speaker, turn) -> {
            if (!current(speaker).isEmpty()) {
                all.add(new Turn(speaker, current(speaker), turn.startedAt));
            }
        });
        all.sort(Comparator.comparingLong(Turn::startedAt));
        return all;
    }

    /** The last part of the talk as text for a language model. */
    String asText() {
        StringBuilder text = new StringBuilder();
        for (Turn turn : all()) {
            text.append(turn.speaker() == Speaker.PERSON ? "Person: " : "Assistant: ").append(turn.text()).append('\n');
        }
        return text.length() > LONGEST_TEXT ? text.substring(text.length() - LONGEST_TEXT) : text.toString();
    }
}
