package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;

/**
 * Mock {@link ChatModel} for the tool guardrail tests: it first asks to call its only tool with {@code original}, then
 * answers with the tool result it got, so that a test sees what the LLM saw.
 */
public class ToolGuardrailChatModelMock implements ChatModel {

    /** Creates a new instance. */
    public ToolGuardrailChatModelMock() {}

    @Override
    public ChatResponse doChat(ChatRequest chatRequest) {
        ChatMessage last = chatRequest.messages().get(chatRequest.messages().size() - 1);
        if (last instanceof ToolExecutionResultMessage toolResult) {
            return ChatResponse.builder()
                    .aiMessage(AiMessage.from(toolResult.text()))
                    .build();
        }
        ToolSpecification tool = chatRequest.toolSpecifications().get(0);
        String argument = tool.parameters().properties().keySet().iterator().next();
        return ChatResponse.builder()
                .aiMessage(AiMessage.from(ToolExecutionRequest.builder()
                        .id("1")
                        .name(tool.name())
                        .arguments("{\"" + argument + "\":\"original\"}")
                        .build()))
                .build();
    }

    /**
     * Creates a new builder.
     *
     * @return a new builder instance
     */
    public static ToolGuardrailChatModelMockBuilder builder() {
        return new ToolGuardrailChatModelMockBuilder();
    }

    /** Required by {@link dev.langchain4j.cdi.plugin.CommonLLMPluginCreator} for plugin-based instantiation. */
    public static class ToolGuardrailChatModelMockBuilder {

        /** Creates a new instance. */
        public ToolGuardrailChatModelMockBuilder() {}

        /**
         * Builds the mock.
         *
         * @return a new {@link ToolGuardrailChatModelMock}
         */
        public ToolGuardrailChatModelMock build() {
            return new ToolGuardrailChatModelMock();
        }
    }
}
