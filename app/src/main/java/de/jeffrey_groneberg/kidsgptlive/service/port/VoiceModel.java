package de.jeffrey_groneberg.kidsgptlive.service.port;

/**
 * The model that listens and speaks at the same time. Sound is always 24 kHz, 16 bit, mono, little endian.
 */
public interface VoiceModel {
    /**
     * @param rules what is the same in every talk, so a service that remembers it has to learn it only once
     * @param today what is different: the person and the time
     */
    record Instructions(String rules, String today) {
        public String all() {
            return rules + today;
        }
    }

    /**
     * Opens a new conversation. It is ready when {@link Listener#onReady} is called.
     *
     * @throws ModelException when the model cannot be reached
     */
    Conversation open(Instructions instructions, Listener listener);

    /** What we can tell the model. */
    interface Conversation {
        /** Sound from the microphone. */
        void hear(byte[] sound);

        /**
         * Something the model should say. It may use its own words.
         *
         * @param requestId the request that this answers, or null
         */
        void say(String requestId, String text);

        /** Something the model should know without saying it. */
        void know(String text);

        /** A new rule for how the model behaves. */
        void instruct(String text);

        void close();
    }

    /** What the model tells us. Called from network threads, so hand the work over quickly. */
    interface Listener {
        /** The content filter has ended the whole conversation, not only one answer. */
        String FILTERED = "content";

        void onReady();

        /** The next 100 ms of sound, including silence. */
        void onSound(byte[] sound);

        /** Words the model speaks, with the place in the sound where they are heard, in milliseconds. */
        void onSpoken(String words, long start, long end);

        /** Words the person has just said. They arrive while the person is still speaking. */
        void onHeard(String words);

        /** The model needs help: a picture, a search or careful thinking. */
        void onRequest(String requestId);

        /** The content filter of the service stopped an answer. */
        void onBlocked();

        /** @param reason {@link #FILTERED} or anything else that helps to find a mistake */
        void onClosed(String reason);
    }
}
