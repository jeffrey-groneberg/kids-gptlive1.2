package de.jeffrey_groneberg.kidsgptlive.config;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Everything that can be configured from outside, see {@code application.yaml}. */
@ConfigurationProperties("assist")
public record AssistProperties(Azure azure, Talk talk, Map<String, Price> prices) {

    /**
     * Where the models live. There are no keys: the app signs in with Microsoft Entra ID.
     *
     * @param resource             the name of the Foundry resource. All of its addresses begin with it
     * @param liveDeployment       talks with the family
     * @param sceneDeployment      invents scenes while people already talk about something, so it has to be fast
     * @param firstSceneDeployment invents the first scene of a talk. It can be the same one
     * @param imageDeployment      paints. Its name also tells which version it is, because version 2.6 needs a green screen
     * @param applicationInsights  the connection string of Application Insights, or empty if nothing should be recorded
     */
    public record Azure(
            String resource,
            String liveDeployment,
            String textDeployment,
            String sceneDeployment,
            String firstSceneDeployment,
            String imageDeployment,
            String voice,
            String applicationInsights) {

        public Azure {
            if (!resource.matches("[a-zA-Z0-9-]{2,64}")) {
                throw new IllegalArgumentException("Set FOUNDRY_RESOURCE to the name of your Microsoft Foundry resource. "
                        + "After \"azd up\", the command \"azd env get-value FOUNDRY_RESOURCE\" shows it.");
            }
        }

        public String openAiEndpoint() {
            return "https://" + resource + ".openai.azure.com";
        }

        public String contentSafetyEndpoint() {
            return "https://" + resource + ".cognitiveservices.azure.com";
        }

        public String imageEndpoint() {
            return "https://" + resource + ".services.ai.azure.com";
        }
    }

    /** Euros for a million tokens, or cents for one piece. Whatever does not apply is 0. */
    public record Price(double read, double cached, double stored, double storedAllDay, double written, double piece) {
    }

    /** @param idleSeconds the microphone switches off after this much silence */
    public record Talk(int idleSeconds) {
    }
}
