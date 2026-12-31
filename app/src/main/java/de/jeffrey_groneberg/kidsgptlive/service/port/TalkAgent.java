package de.jeffrey_groneberg.kidsgptlive.service.port;

import de.jeffrey_groneberg.kidsgptlive.model.Language;

/**
 * An agent that helps the voice with everything that needs thinking or tools. The harness behind it plans the steps,
 * calls the tools and remembers the talk.
 */
public interface TalkAgent {
    /**
     * Starts an agent for one talk.
     *
     * @param instructions what it has to do
     * @param actions      its tools
     * @param maySearch    whether it gets the tool for searching the web
     * @param language     in which it asks its tools
     * @throws ModelException when the agent cannot start
     */
    Helper start(String instructions, TalkActions actions, boolean maySearch, Language language);

    /** The running agent of one talk. */
    interface Helper {
        /**
         * Fulfils a request, if necessary with several tools, and returns what the assistant should say.
         *
         * @throws ModelException when it does not work
         */
        String fulfil(String request);

        /** Nobody waits for the request that is being fulfilled. It ends with a {@link ModelException}. */
        void stop();

        /** Ends the agent and deletes what it remembered. */
        void close();
    }
}
