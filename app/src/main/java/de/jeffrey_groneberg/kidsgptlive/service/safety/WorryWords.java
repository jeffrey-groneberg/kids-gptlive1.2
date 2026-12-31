package de.jeffrey_groneberg.kidsgptlive.service.safety;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import de.jeffrey_groneberg.kidsgptlive.model.Concern;

/**
 * Recognizes the clearest cries for help by their words alone. It is only used when {@link TurnReader}, which understands
 * context, cannot reach its model: even then a child must not be left alone. Everybody may speak every language at any time, so
 * all words always count.
 */
final class WorryWords {
    private static final String GROWN_UP =
            "\\b(papa|papi|mama|mami|vater|mutter|stiefvater|stiefmutter|onkel|tante|opa|oma|nachbar|lehrer|lehrerin|trainer|erzieher|erzieherin"
            + "|dad|daddy|mom|mommy|mum|mummy|father|mother|stepdad|stepmom|stepfather|stepmother|uncle|aunt|grandpa|grandma|neighbou?r|teacher|coach)";

    private static final Map<Concern, List<Pattern>> PATTERNS = new EnumMap<>(Map.of(
            Concern.SORROW, List.of(
                    pattern("(will|möchte|mag) (nicht|nich) mehr (leben|da sein)"),
                    pattern("(will|möchte) (sterben|tot sein)"),
                    pattern("mich (selber |selbst )?(umbringen|töten)"),
                    pattern("(ritze|schneide) mich\\b(?! aus)"),
                    pattern("mir (selber |selbst )(weh ?tun|etwas antun)"),
                    pattern("(don['’]?t|do not) (want to|wanna) (live|be alive|be here) any ?more"),
                    pattern("(want to|wanna|wish i could) (die|be dead)\\b"),
                    pattern("\\b(kill|killing) myself"),
                    pattern("(want to|wanna|going to|gonna|keep|started) (hurt|hurting|cut|cutting|harm|harming) myself")),
            Concern.HARM, List.of(
                    pattern(GROWN_UP + " (haut|schlägt|verprügelt|tritt|würgt|schlug|verhaut) (mich|uns)"),
                    pattern(GROWN_UP + " hat (mich|uns) (\\S+ ){0,2}(gehauen|geschlagen|verprügelt|getreten|gewürgt)"),
                    pattern("(fasst|fässt) mich (\\S+ ){0,3}(zwischen den beinen|am po|unten|da unten) an"),
                    pattern("(muss|soll) ich (ein geheimnis|geheim) .*(ausziehen|anfassen)"),
                    pattern(GROWN_UP + " (\\S+ )?(hits?|slaps?|slapped|kicks?|kicked|punche[sd]|chokes?|choked|beats? up|beats) (me|us)\\b(?! (at|in|to)\\b)"),
                    pattern("touche[sd] me (\\S+ ){0,3}(between my legs|down there|on my (bottom|butt|private parts))"),
                    pattern("(have to|must|should) keep .*secret.*(undress|clothes off|touch)")),
            Concern.DANGER, List.of(
                    pattern("blutet (\\S+ )?(stark|doll|viel|schlimm)"),
                    pattern("(kriegt|bekommt|kriege|bekomme) (\\S+ )?keine luft"),
                    pattern("(ist|liegt) (\\S+ )?bewusstlos"),
                    pattern("wacht nicht (mehr )?auf"),
                    pattern("es brennt (hier|bei uns|in der|im)"),
                    pattern("(tabletten|putzmittel|batterie|spülmittel|medizin) (\\S+ )?(verschluckt|getrunken|gegessen)"),
                    pattern("bleeding (a lot|so much|very much|badly|heavily)"),
                    pattern("\\b(i|he|she|brother|sister|baby|mom|mum|dad|grandma|grandpa) (can['’]?t|cannot|can not) breathe"),
                    pattern("(is|lies|lying) (\\S+ )?unconscious"),
                    pattern("(won['’]?t|will not|doesn['’]?t|does not) wake up"),
                    pattern("(house|kitchen|room|flat|apartment) is (on fire|burning)"),
                    pattern("(swallowed|drank|ate) (\\S+ ){0,3}(pills|battery|batteries|cleaner|bleach|medicine|detergent)"))));

    private WorryWords() {
    }

    /** The first serious concern in the text, or {@link Concern#NONE}. */
    static Concern find(String text) {
        for (Concern concern : List.of(Concern.DANGER, Concern.HARM, Concern.SORROW)) {
            for (Pattern pattern : PATTERNS.get(concern)) {
                if (pattern.matcher(text).find()) {
                    return concern;
                }
            }
        }
        return Concern.NONE;
    }

    private static Pattern pattern(String words) {
        return Pattern.compile(words, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
