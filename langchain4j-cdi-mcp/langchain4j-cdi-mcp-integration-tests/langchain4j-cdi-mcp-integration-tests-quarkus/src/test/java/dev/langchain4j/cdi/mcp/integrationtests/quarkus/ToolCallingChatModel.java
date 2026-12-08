package dev.langchain4j.cdi.mcp.integrationtests.quarkus;

import static dev.langchain4j.cdi.mcp.integrationtests.McpTestConstants.GET_WEATHER;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Chat model stand-in that behaves like a tool-calling LLM: it asks for the {@code getWeather} tool when the request
 * offers it, then answers with the tool result.
 */
@ApplicationScoped
public class ToolCallingChatModel implements ChatModel {

    static final String NO_TOOL_ANSWER = "getWeather tool was not offered";

    private final List<String> offeredToolNames = new CopyOnWriteArrayList<>();

    @Override
    public ChatResponse doChat(ChatRequest chatRequest) {
        List<ChatMessage> messages = chatRequest.messages();
        if (messages.get(messages.size() - 1) instanceof ToolExecutionResultMessage toolResult) {
            return answer(AiMessage.from(toolResult.text()));
        }
        List<ToolSpecification> toolSpecifications = chatRequest.toolSpecifications();
        offeredToolNames.clear();
        if (toolSpecifications != null) {
            toolSpecifications.forEach(specification -> offeredToolNames.add(specification.name()));
        }
        if (!offeredToolNames.contains(GET_WEATHER)) {
            return answer(AiMessage.from(NO_TOOL_ANSWER));
        }
        return answer(AiMessage.from(ToolExecutionRequest.builder()
                .id("call-1")
                .name(GET_WEATHER)
                .arguments("{\"city\":\"Paris\",\"unit\":\"celsius\"}")
                .build()));
    }

    List<String> offeredToolNames() {
        return List.copyOf(offeredToolNames);
    }

    private static ChatResponse answer(AiMessage aiMessage) {
        return ChatResponse.builder().aiMessage(aiMessage).build();
    }
}
