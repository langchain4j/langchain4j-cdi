package dev.langchain4j.cdi.agenticai.tck;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The model behind the {@code LargeLanguageModel} during a TCK run, as the TCK Reference Guide asks for it ("Setting up
 * the model"): the default {@link ChatModel} bean of every test archive, added by {@link TckModelArchive}.
 *
 * <p>Given the rendered prompt, the last user message of the request, it
 *
 * <ul>
 *   <li>fails when the prompt contains {@value #FAIL}, as a failing model service would;
 *   <li>answers the prompts rendered earlier in the same workflow, oldest first and one per line, when the prompt is
 *       {@value #HISTORY}. The conversation of a workflow is the memory the facade keeps for it, so these are the
 *       earlier user messages of the request, history requests left out;
 *   <li>answers the prompt itself otherwise.
 * </ul>
 *
 * <p>The tokens are those of {@code ee.jakarta.tck.ai.agent.framework.TckPrompts}, repeated here: that class is in the
 * test archives, not on the class path of an implementation library.
 */
@ApplicationScoped
public class TckChatModel implements ChatModel {

    static final String FAIL = "[tck:fail]";
    static final String HISTORY = "[tck:history]";

    @Override
    public ChatResponse doChat(ChatRequest request) {
        List<String> prompts = request.messages().stream()
                .filter(UserMessage.class::isInstance)
                .map(TckChatModel::text)
                .toList();
        String prompt = prompts.isEmpty() ? "" : prompts.get(prompts.size() - 1);
        if (prompt.contains(FAIL)) {
            throw new IllegalStateException("The TCK model fails on " + FAIL);
        }
        String answer = HISTORY.equals(prompt)
                ? prompts.subList(0, prompts.size() - 1).stream()
                        .filter(earlier -> !HISTORY.equals(earlier))
                        .collect(Collectors.joining("\n"))
                : prompt;
        return ChatResponse.builder().aiMessage(AiMessage.from(answer)).build();
    }

    private static String text(ChatMessage message) {
        UserMessage user = (UserMessage) message;
        return user.hasSingleText() ? user.singleText() : "";
    }
}
