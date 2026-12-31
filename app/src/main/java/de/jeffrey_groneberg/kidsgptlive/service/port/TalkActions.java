package de.jeffrey_groneberg.kidsgptlive.service.port;

/**
 * What the agent can do in a talk. The harness offers these methods to the model as tools and calls them. Every
 * method answers with a short text for the model, which tells it what has happened.
 */
public interface TalkActions {
    /** Starts to paint a picture and returns at once. The talk itself tells when it is finished. */
    String paint(String title, String description, boolean replacesTheLast);

    /**
     * Shows a real photo.
     *
     * @param topic a German noun for the search
     * @param wish  everything that should be seen
     */
    String showPhoto(String topic, String wish);

    /** Looks something up on the web. */
    String searchWeb(String question);
}
