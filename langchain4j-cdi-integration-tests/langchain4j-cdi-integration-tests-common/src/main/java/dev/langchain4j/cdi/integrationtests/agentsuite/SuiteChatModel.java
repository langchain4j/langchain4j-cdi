package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The chat model of the scenarios, registered as the plugin {@code agent-suite-model}. Its answer says what it was
 * sent, so that a test sees what reached the model:
 *
 * <ul>
 *   <li>{@code [fail]} in the prompt: the model fails;
 *   <li>{@code [json] word}: a JSON object with the word as {@code team} and its length as {@code priority};
 *   <li>{@code [tool] word}, when the request has a tool: the model asks for the tool with the word, then answers
 *       {@code tool said} and what the tool returned;
 *   <li>otherwise {@code system=<the system message, or none>;turn=<the number of user messages>;<the prompt>}.
 * </ul>
 *
 * <p>A model registered with the property {@code label} starts its answers with it: a test then knows which of two
 * models answered.
 */
public class SuiteChatModel implements ChatModel {

    private static final Pattern JSON = Pattern.compile("\\[json] (\\w+)");
    private static final Pattern TOOL = Pattern.compile("\\[tool] (\\w+)");

    private final String label;

    /** Creates a model without a label. */
    public SuiteChatModel() {
        this("");
    }

    /**
     * Creates a model.
     *
     * @param label what its answers start with, nothing for no label
     */
    public SuiteChatModel(String label) {
        this.label = label == null || label.isEmpty() ? "" : label + " ";
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        List<ChatMessage> messages = request.messages();
        ChatMessage last = messages.get(messages.size() - 1);
        if (last instanceof ToolExecutionResultMessage toolResult) {
            return answer("tool said " + toolResult.text());
        }
        String prompt = last instanceof UserMessage user ? user.singleText() : "";
        if (prompt.contains("[fail]")) {
            throw new IllegalStateException("The model of the scenarios fails when it is told to");
        }
        Matcher json = JSON.matcher(prompt);
        if (json.find()) {
            return answer("{\"team\":\"" + json.group(1) + "\",\"priority\":"
                    + json.group(1).length() + "}");
        }
        Matcher tool = TOOL.matcher(prompt);
        List<ToolSpecification> tools = request.toolSpecifications();
        if (tool.find() && tools != null && !tools.isEmpty()) {
            // The tools of the scenarios have one parameter
            ToolSpecification specification = tools.get(0);
            String argument =
                    specification.parameters().properties().keySet().iterator().next();
            return ChatResponse.builder()
                    .aiMessage(AiMessage.from(ToolExecutionRequest.builder()
                            .id("1")
                            .name(specification.name())
                            .arguments("{\"" + argument + "\":\"" + tool.group(1) + "\"}")
                            .build()))
                    .build();
        }
        String system = messages.stream()
                .filter(SystemMessage.class::isInstance)
                .map(message -> ((SystemMessage) message).text())
                .findFirst()
                .orElse("none");
        long turn = messages.stream().filter(UserMessage.class::isInstance).count();
        return answer("system=" + system + ";turn=" + turn + ";" + prompt);
    }

    private ChatResponse answer(String text) {
        return ChatResponse.builder().aiMessage(AiMessage.from(label + text)).build();
    }

    /**
     * Creates a new builder.
     *
     * @return a new builder instance
     */
    public static SuiteChatModelBuilder builder() {
        return new SuiteChatModelBuilder();
    }

    /** Required by {@link dev.langchain4j.cdi.plugin.CommonLLMPluginCreator} for plugin-based instantiation. */
    public static class SuiteChatModelBuilder {

        private String label;

        /** Creates a new instance. */
        public SuiteChatModelBuilder() {}

        /**
         * Sets what the answers of the model start with.
         *
         * @param label the label
         * @return this builder
         */
        public SuiteChatModelBuilder label(String label) {
            this.label = label;
            return this;
        }

        /**
         * Builds the model.
         *
         * @return a new {@link SuiteChatModel}
         */
        public SuiteChatModel build() {
            return new SuiteChatModel(label);
        }
    }
}
