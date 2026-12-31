package de.jeffrey_groneberg.kidsgptlive.model;

import java.util.List;

/**
 * What the parents can decide.
 *
 * @param language      what the assistant speaks and the page shows, or null for the language of the browser
 * @param assistantName what the family calls the assistant
 * @param homeworkHints true: help with exercises by giving hints. False: tell the solution as well
 * @param keepDays      talks older than this are deleted
 * @param webSearch     whether children may ask questions that need the web
 * @param blockedSites  websites that are never searched for children
 */
public record FamilySettings(Language language, String assistantName, boolean homeworkHints, int keepDays, boolean webSearch,
                             List<String> blockedSites) {
    public static final FamilySettings DEFAULT = new FamilySettings(null, "Blubb", true, 30, true, List.of());

    public FamilySettings {
        if (assistantName == null || assistantName.isBlank() || assistantName.length() > 20) {
            throw new InvalidInputException(Text.ASSISTANT_NAME_LENGTH);
        }
        if (keepDays < 1 || keepDays > 3650) {
            throw new InvalidInputException(Text.KEEP_DAYS);
        }
        blockedSites = blockedSites.stream().map(String::strip).filter(site -> !site.isEmpty()).distinct().toList();
        for (String site : blockedSites) {
            // The search can only leave out whole websites, not single pages.
            if (!site.matches("[a-z0-9.-]+\\.[a-z]{2,}")) {
                throw new InvalidInputException(Text.ONLY_WHOLE_SITES, site);
            }
        }
    }
}
