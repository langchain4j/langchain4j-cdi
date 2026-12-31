package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.ChatModelSupplier;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;

/** AI sub-agent with a chat memory for each memory id. It brings its model, not to add one to the application. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSimpleAgent(
        name = "rememberingAgent",
        chatModelName = "",
        chatMemoryProviderName = "recordedMemories",
        outputKey = "answer")
public interface RememberingAgentService {

    /**
     * Sends a message to the model.
     *
     * @param memoryId the memory id of the agentic scope
     * @return the answer of the model
     */
    @Agent(description = "Says hello")
    @UserMessage("hello")
    String hello(@MemoryId Object memoryId);

    /** @return a model that always gives the same answer */
    @ChatModelSupplier
    static ChatModel model() {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from("hi")).build();
            }
        };
    }
}
