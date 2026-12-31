package de.jeffrey_groneberg.kidsgptlive.client;

/**
 * Leaves only what somebody has really said. Some models also write down what they could not understand: "[mouth noise]" or
 * "[unintelligible]". Nobody has said that, so it is neither shown nor answered, and it does not keep a talk going.
 *
 * <p>The text arrives in pieces, and such a note can begin in one and end in the next. Sometimes its end never comes. A note is short, so
 * when it becomes too long, people are speaking again.
 */
public final class SpokenWords {
    private static final int LONGEST_NOTE = 32;

    /** What was read since the bracket, or -1 outside of a note. */
    private int inNote = -1;

    /** @return the spoken words of this piece, or an empty text if there are none */
    public String in(String piece) {
        StringBuilder words = new StringBuilder();
        boolean hadNote = inNote >= 0;
        if (hadNote && piece.indexOf(']') < 0 && inNote + piece.length() > LONGEST_NOTE) {
            inNote = -1;
        }
        for (int i = 0; i < piece.length(); i++) {
            char letter = piece.charAt(i);
            if (letter == '[') {
                inNote = 0;
                hadNote = true;
            } else if (letter == ']') {
                inNote = -1;
            } else if (inNote >= 0) {
                inNote++;
            } else {
                words.append(letter);
            }
        }
        return hadNote && words.chars().noneMatch(Character::isLetterOrDigit) ? "" : words.toString();
    }
}
