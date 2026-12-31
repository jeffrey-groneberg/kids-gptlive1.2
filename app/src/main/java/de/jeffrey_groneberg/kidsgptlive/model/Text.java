package de.jeffrey_groneberg.kidsgptlive.model;

import java.util.stream.Stream;

/**
 * Everything that the server itself says or writes to the family, in every language. The other texts are on the page, in
 * {@code texts.ts}, and the sentences for serious moments are recorded, in {@code resources/clips}.
 */
public enum Text {
    EVERYBODY("Alle zusammen", "Everybody"),
    NEW_TALK("Neues Gespräch", "New conversation"),
    PHOTO("Foto", "Photo"),
    /** The title of a page and the name of its website. */
    PAGE("%s im %s", "%s in the %s"),

    // ---- What the assistant says during a talk

    HELLO_EVERYBODY("Hallo! Was wollt ihr wissen?", "Hello! What would you like to know?"),
    HELLO("Hallo %s! Was möchtest du wissen?", "Hello %s! What would you like to know?"),
    WELCOME_BACK("Schön, dass du wieder da bist! Wollen wir bei „%s“ weitermachen?", "Nice to see you again! Shall we go on with “%s”?"),
    PICTURE_IS_READY("Fertig! Schau mal, hier ist dein Bild: %s.", "Done! Look, here is your picture: %s."),
    PICTURE_IS_NOT_SHOWN("Das Bild ist fertig, aber ich zeige es nicht, weil %s. Wollen wir es anders malen?",
            "The picture is ready, but I’m not going to show it because %s. Shall we paint it in another way?"),
    PICTURE_IS_REFUSED("Das kann ich nicht malen, weil %s. Hast du eine andere Idee?", "I can’t paint that because %s. Do you have another idea?"),
    PICTURE_FAILED("Das Bild „%s“ hat gerade nicht geklappt. Soll ich es noch mal versuchen?", "The picture “%s” didn’t work out. Shall I try again?"),
    PHOTO_IS_NOT_SHOWN("Dieses Foto zeige ich nicht, weil %s. Zeig mir gern etwas anderes!", "I’m not going to show this photo because %s. Do show me something else!"),
    REFUSED("Das kann ich nicht machen, weil %s. Hast du eine andere Idee?", "I can’t do that because %s. Do you have another idea?"),
    FAILED("Das hat gerade nicht geklappt. Wollen wir es noch mal versuchen?", "That didn’t work just now. Shall we try again?"),
    FOUND_BUT_NOT_READ("Ich habe etwas gefunden, aber ich lese es nicht vor, weil %s.", "I found something, but I’m not going to read it out because %s."),
    ONE_MOMENT("Einen Moment noch, gleich hab ich es.", "Just a moment, I nearly have it."),
    NO_INTERNET("Ich erreiche gerade das Internet nicht. Versuch es gleich noch mal.", "I can’t reach the internet right now. Please try again in a moment."),
    DISCONNECTED("Die Verbindung ist weg. Tipp mich noch mal an.", "The connection is gone. Please tap me again."),

    // ---- Notes for the parents

    SERIOUS("Es ging um etwas Ernstes. Die Worte werden zum Schutz des Kindes nicht angezeigt.",
            "It was about something serious. The words aren’t shown, to protect the child."),
    NOT_SAID("Nicht gesagt, weil %s.", "Not said because %s."),
    STOPPED("Gestoppt wurde: „%s“", "What was stopped: “%s”"),
    SAID_BEFORE("Vorher gesagt: „%s“", "Said before: “%s”"),

    // ---- Problems on the page

    INCOMPLETE("Die Eingabe ist nicht vollständig.", "Something is missing."),
    PIN_NEEDED("Dafür brauchst du die Eltern-PIN.", "You need the parents’ PIN for that."),
    PIN_WRONG("Die PIN stimmt nicht.", "The PIN isn’t right."),
    PIN_WRONG_TOO_OFTEN("Das war zu oft falsch. Bitte warte fünf Minuten.", "That was wrong too often. Please wait for five minutes."),
    PIN_LENGTH("Die PIN braucht 4 bis 8 Ziffern.", "The PIN needs 4 to 8 digits."),
    NAME_LENGTH("Der Name braucht 1 bis 30 Zeichen.", "The name needs 1 to 30 characters."),
    ASSISTANT_NAME_LENGTH("Der Name des Assistenten braucht 1 bis 20 Zeichen.", "The name of the assistant needs 1 to 20 characters."),
    KEEP_DAYS("Gespräche können 1 bis 3650 Tage aufgehoben werden.", "Conversations can be kept for 1 to 3650 days."),
    ONLY_WHOLE_SITES("Bitte nur ganze Webseiten wie beispiel.de eintragen: %s", "Please enter only whole websites, such as example.com: %s"),
    LIMIT_TOO_HIGH("Das Limit kann bis zu 100 Euro am Tag betragen.", "The limit can be up to 100 euros a day."),
    PROFILE_IS_GONE("Dieses Profil gibt es nicht.", "This profile doesn’t exist."),
    PROFILE_STAYS("Dieses Profil ist für alle da und kann nicht gelöscht werden.", "This profile is for everybody and can’t be deleted."),
    PROFILE_STAYS_STRICT("Dieses Profil ist für alle da und bleibt deshalb kindersicher.", "This profile is for everybody, so it stays suitable for children."),
    TALK_IS_GONE("Dieses Gespräch gibt es nicht mehr.", "This conversation doesn’t exist any more."),
    TALK_IS_OVER("Das Gespräch ist schon vorbei. Starte es noch mal und scanne den neuen Code.", "The conversation is already over. Start it again and scan the new code."),
    TALK_OF_SOMEBODY_ELSE("Dieses Gespräch gehört zu jemand anderem.", "This conversation belongs to somebody else."),
    PICTURE_IS_GONE("Dieses Bild gibt es nicht mehr.", "This picture doesn’t exist any more."),
    SHAPE_IS_GONE("Diese Form gibt es nicht.", "This shape doesn’t exist.");

    private final String german;
    private final String english;

    Text(String german, String english) {
        this.german = german;
        this.english = english;
    }

    /** @param values take the places of %s */
    public String in(Language language, Object... values) {
        return String.format(switch (language) {
            case DE -> german;
            case EN -> english;
        }, values);
    }

    /** Is it this text in any language? */
    public boolean is(String text) {
        return Stream.of(Language.values()).anyMatch(language -> in(language).equals(text));
    }
}
