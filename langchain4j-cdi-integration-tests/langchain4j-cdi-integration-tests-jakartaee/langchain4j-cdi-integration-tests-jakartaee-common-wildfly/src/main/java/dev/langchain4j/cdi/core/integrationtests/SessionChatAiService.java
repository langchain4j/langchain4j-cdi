package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterAIService;
import jakarta.enterprise.context.SessionScoped;

/** Session-scoped AI service, whose chat memory belongs to its instance. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterAIService(
        scope = SessionScoped.class,
        chatModelName = "agent-suite-model",
        chatMemoryProviderName = "instanceMemories")
public interface SessionChatAiService {

    /**
     * Sends a message.
     *
     * @param message the message
     * @return what the model was sent
     */
    String chat(String message);
}
