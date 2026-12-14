package dev.langchain4j.cdi.aiservice;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrailRequest;
import dev.langchain4j.guardrail.ToolInputGuardrailResult;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrailRequest;
import dev.langchain4j.guardrail.ToolOutputGuardrailResult;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The tool, guardrails and chat model shared by the tests of the tool guardrails of AI services and agents. */
public final class ToolGuardrailFixtures {

    private ToolGuardrailFixtures() {}

    /** A tool recording the texts it is called with. */
    public static class Echo {

        public final List<String> texts = new CopyOnWriteArrayList<>();

        @Tool("Echoes a text")
        public String echo(String text) {
            texts.add(text);
            return "echo:" + text;
        }
    }

    /** Replaces the text that the LLM asks to echo. */
    public static class RewritingInputGuardrail implements ToolInputGuardrail {

        @Override
        public ToolInputGuardrailResult validate(ToolInputGuardrailRequest request) {
            return successWith("{\"arg0\":\"rewritten\"}");
        }
    }

    /** Replaces the result of the tool. */
    public static class ReplacingOutputGuardrail implements ToolOutputGuardrail {

        @Override
        public ToolOutputGuardrailResult validate(ToolOutputGuardrailRequest request) {
            return successWith("guarded:" + request.text());
        }
    }

    /**
     * A chat model that first asks to echo {@code original}, then answers with the tool result it got, so that a test
     * sees what the LLM saw.
     */
    public static class EchoingChatModel implements ChatModel {

        @Override
        public ChatResponse doChat(ChatRequest request) {
            ChatMessage last = request.messages().get(request.messages().size() - 1);
            AiMessage answer = last instanceof ToolExecutionResultMessage toolResult
                    ? AiMessage.from(toolResult.text())
                    : AiMessage.from(ToolExecutionRequest.builder()
                            .id("1")
                            .name("echo")
                            .arguments("{\"arg0\":\"original\"}")
                            .build());
            return ChatResponse.builder().aiMessage(answer).build();
        }
    }
}
