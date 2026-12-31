package de.jeffrey_groneberg.kidsgptlive.service.port;

import java.time.ZoneId;
import java.util.List;

import de.jeffrey_groneberg.kidsgptlive.model.Language;
import de.jeffrey_groneberg.kidsgptlive.model.Link;

/** Finds current knowledge on the web. */
public interface WebSearch {
    /** @param pages where it comes from, the most important one first. Nobody has checked them yet. */
    record Answer(String text, List<Link> pages) {
    }

    /**
     * Returns what web pages say about a question, together with the names of the pages.
     *
     * @param language     of the answer
     * @param zone         tells roughly where the person is, for example for the weather
     * @param forChildren  prefer sources for children and leave out cruel details
     * @param blockedSites websites that must not be used
     * @throws ModelException when the search does not work
     */
    Answer search(String question, Language language, ZoneId zone, boolean forChildren, List<String> blockedSites);
}
