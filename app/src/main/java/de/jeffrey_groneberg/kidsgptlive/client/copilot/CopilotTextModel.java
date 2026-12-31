package de.jeffrey_groneberg.kidsgptlive.client.copilot;

import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.microsoft.copilot.AllowCopilotExperimental;
import com.microsoft.copilot.CopilotSession;
import com.microsoft.copilot.generated.AssistantMessageEvent;
import com.microsoft.copilot.rpc.BlobAttachment;
import com.microsoft.copilot.rpc.MessageOptions;
import de.jeffrey_groneberg.kidsgptlive.service.port.ModelException;
import de.jeffrey_groneberg.kidsgptlive.service.port.TextModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Single questions with an answer in a fixed form, for example "Is this sentence right for a child?". */
@Component
@AllowCopilotExperimental
class CopilotTextModel implements TextModel {
    private static final Logger log = LoggerFactory.getLogger(CopilotTextModel.class);
    private static final long LONGEST_ANSWER = 60_000;

    private final CopilotRuntime runtime;
    private final JsonMapper json;

    CopilotTextModel(CopilotRuntime runtime, JsonMapper json) {
        this.runtime = runtime;
        this.json = json;
    }

    @Override
    public <T> T ask(String instructions, String input, Map<String, Object> schema, Class<T> type, Effort effort) {
        return ask(instructions, new MessageOptions().setPrompt(input), schema, type, effort);
    }

    @Override
    public <T> T askAboutPicture(String instructions, String input, byte[] jpeg, Map<String, Object> schema,
                                 Class<T> type, Effort effort) {
        BlobAttachment picture = new BlobAttachment()
                .setData(Base64.getEncoder().encodeToString(jpeg))
                .setMimeType("image/jpeg")
                .setDisplayName("foto.jpg");
        return ask(instructions, new MessageOptions().setPrompt(input).setAttachments(List.of(picture)), schema, type,
                effort);
    }

    private <T> T ask(String instructions, MessageOptions message, Map<String, Object> schema, Class<T> type,
                      Effort effort) {
        CopilotSession session = runtime.open("questions to the small model", instructions, List.of(), effort.name().toLowerCase());
        log.trace("Instructions:\n{}\nTalk:\n{}\n---", instructions, message.getPrompt());
        try {
            AssistantMessageEvent answer = CopilotRuntime.result(
                    session.sendAndWait(message.setResponseSchema(schema), LONGEST_ANSWER));
            if (answer == null || answer.getData().content() == null) {
                throw new ModelException("The text model gave no answer", false);
            }
            return json.readValue(answer.getData().content(), type);
        } catch (JacksonException e) {
            // Instead of the agreed format it has written something like "I'm sorry". So it does not want to talk about this.
            throw new ModelException("The text model refused to answer", true);
        } finally {
            runtime.discard(session);
        }
    }
}
