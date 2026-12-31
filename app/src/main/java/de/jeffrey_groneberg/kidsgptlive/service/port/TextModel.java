package de.jeffrey_groneberg.kidsgptlive.service.port;

import java.util.Map;

/**
 * The thinking model behind the voice. It never talks to the family directly: it returns small JSON documents that
 * our own code reads and checks.
 */
public interface TextModel {
    /** How hard the model may think. More effort gives better answers and takes longer. */
    enum Effort { NONE, LOW, MEDIUM }

    /**
     * Asks a question and gets an object back.
     *
     * @param instructions what the model has to do
     * @param input        the material it works with
     * @param schema       what the answer has to look like, see {@link JsonSchema}
     * @param type         the Java record that the answer is read into
     * @throws ModelException when there is no answer
     */
    <T> T ask(String instructions, String input, Map<String, Object> schema, Class<T> type, Effort effort);

    /** The same, but the model also sees a JPEG picture. */
    <T> T askAboutPicture(String instructions, String input, byte[] jpeg, Map<String, Object> schema, Class<T> type,
                          Effort effort);
}
