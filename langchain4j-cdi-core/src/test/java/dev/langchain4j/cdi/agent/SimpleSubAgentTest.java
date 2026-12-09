package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.AgentExecutor;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

/** Tests a simple agent with an {@code @Agent} method used as the sub-agent of another agent. */
class SimpleSubAgentTest {

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent
    public interface Writer {

        @Agent(name = "writer", description = "Writes an article", outputKey = "text")
        @UserMessage("Write about {{topic}}")
        String write(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(name = "summarizer", description = "Summarizes an article", outputKey = "summary")
    public interface Summarizer {

        @Agent(name = "writer", description = "Writes an article", outputKey = "text")
        @UserMessage("Summarize {{topic}}")
        String summarize(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"writer"},
            outputKey = "text")
    interface Publication {

        String publish(@V("topic") String topic);
    }

    @Test
    void outputKeyOfTheAgentMethod_isUsedWhenTheAgentIsASubAgent() {
        Instance<Object> lookup = lookupWithChatModel();
        bind(lookup, "writer", CommonAgentCreator.create(lookup, Writer.class));

        Publication publication = CommonAgentCreator.create(lookup, Publication.class);

        assertEquals("written", publication.publish("cdi"));
    }

    @Test
    void executor_takesWhatTheAgentMethodDeclaresWhenTheStereotypeSetsNothing() {
        Instance<Object> lookup = lookupWithChatModel();

        AgentExecutor executor =
                (AgentExecutor) CommonAgentCreator.toAgentExecutor(CommonAgentCreator.create(lookup, Writer.class));

        assertEquals("writer", executor.name());
        assertEquals("Writes an article", executor.description());
        assertEquals("text", executor.outputKey());
    }

    @Test
    void executor_takesWhatTheStereotypeSetsOverTheAgentMethod() {
        Instance<Object> lookup = lookupWithChatModel();

        AgentExecutor executor =
                (AgentExecutor) CommonAgentCreator.toAgentExecutor(CommonAgentCreator.create(lookup, Summarizer.class));

        assertEquals("summarizer", executor.name());
        assertEquals("Summarizes an article", executor.description());
        assertEquals("summary", executor.outputKey());
    }

    @SuppressWarnings("unchecked")
    private static Instance<Object> lookupWithChatModel() {
        Instance<Object> lookup = lookup();
        Instance<ChatModel> chatModel = mock(Instance.class);
        when(chatModel.isResolvable()).thenReturn(true);
        when(chatModel.get()).thenReturn(new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder()
                        .aiMessage(AiMessage.from("written"))
                        .build();
            }
        });
        doReturn(chatModel).when(lookup).select(ChatModel.class);
        return lookup;
    }
}
