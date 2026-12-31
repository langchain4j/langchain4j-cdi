package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.ChatModelSupplier;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped AI sub-agent with a chat memory for each memory id. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSimpleAgent(
        name = "requestRememberingAgent",
        scope = RequestScoped.class,
        chatModelName = "",
        chatMemoryProviderName = "recordedMemories",
        outputKey = "answer")
public interface RequestRememberingAgentService {

    /**
     * Sends a message to the model.
     *
     * @param memoryId the memory id of the agentic scope
     * @return the answer of the model
     */
    @Agent(description = "Says hello")
    @UserMessage("hello")
    String hello(@MemoryId Object memoryId);

    /** @return the model of the application-scoped agent */
    @ChatModelSupplier
    static ChatModel model() {
        return RememberingAgentService.model();
    }
}
