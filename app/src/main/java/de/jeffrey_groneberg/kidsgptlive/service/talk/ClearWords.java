package de.jeffrey_groneberg.kidsgptlive.service.talk;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** A model needs about a second to read what somebody means. With a few words that is clear at once. */
final class ClearWords {
    private static final Pattern STOP = Pattern.compile(
            "(?i)(?<!\\p{L}|not |n['’]t |nicht )(stopp?|hör auf|be quiet|shut up|sei (mal )?(leise|still))\\P{L}*$");
    /** The "++" keeps a long "mmmmm" from taking forever. */
    private static final Pattern LISTENS = Pattern.compile("(?i)[^\\p{L}?]*+(?:(?:[mh]++|a++ha?+|o++h|wow)[^\\p{L}?]*+)++");

    private static final Set<String> NEVER_LAST = Set.of(
            "a", "an", "the", "my", "your", "and", "or", "because", "than", "um", "uh",
            "ein", "eine", "einen", "einem", "einer", "mein", "meine", "meinen", "und", "oder", "weil", "dass", "als", "äh", "ähm");
    /** "How?" and "And how?" are complete questions. */
    private static final Set<String> NOT_LAST_IN_A_LONGER_ONE = Set.of("how", "wie");
    /** "What is heavier, a car or an elephant?" is only complete with both of them. */
    private static final Pattern COMPARES_WITH_NOTHING = Pattern.compile("\\b(what|which|who|was|wer|welche[rs]?)\\b.*"
            + "\\b(heavier|bigger|smaller|faster|slower|stronger|taller|longer|older|higher"
            + "|schwerer|größer|kleiner|schneller|langsamer|stärker|länger|älter|höher)\\b"
            + "(?!.*\\b(or|than|oder|als)\\b)", Pattern.UNICODE_CHARACTER_CLASS);

    private ClearWords() {
    }

    /** The last words are "stop!" or "be quiet!". */
    static boolean stop(String words) {
        return STOP.matcher(words).find();
    }

    /** "Mhm" and "oh" only show that somebody listens. "Hm?" is a question. */
    static boolean onlyListen(String words) {
        return LISTENS.matcher(words).matches();
    }

    /** Children pause in the middle of a sentence to think: "Can you show me how ..." */
    static boolean areHalfASentence(String words) {
        String text = words.strip().toLowerCase(Locale.ROOT);
        List<String> all = Arrays.stream(text.split("\\P{L}+")).filter(word -> !word.isEmpty()).toList();
        if (all.isEmpty() || text.endsWith("?") || text.endsWith("!")) {
            return false;
        }
        String last = all.getLast();
        return NEVER_LAST.contains(last) || all.size() > 2 && NOT_LAST_IN_A_LONGER_ONE.contains(last) || COMPARES_WITH_NOTHING.matcher(text).find();
    }
}
