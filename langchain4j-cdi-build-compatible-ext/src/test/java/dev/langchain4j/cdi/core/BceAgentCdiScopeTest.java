package dev.langchain4j.cdi.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.control.RequestContextController;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks that the agentic scope of a request-scoped agent lives as long as the request. */
@ExtendWith(WeldJunit5Extension.class)
class BceAgentCdiScopeTest {

    @ApplicationScoped
    @Named("visits")
    public static class Visits {

        @Agent(name = "visits", description = "Counts the visits", outputKey = "visits")
        public int visit(AgenticScope scope) {
            return scope.readState("visits", 0) + 1;
        }
    }

    @ApplicationScoped
    @Named("scopedMemories")
    public static class Memories implements ChatMemoryProvider {
        private final Map<Object, ChatMemory> byId = new ConcurrentHashMap<>();

        public Map<Object, ChatMemory> byId() {
            return byId;
        }

        @Override
        public ChatMemory get(Object memoryId) {
            return byId.computeIfAbsent(memoryId, id -> MessageWindowChatMemory.withMaxMessages(10));
        }
    }

    @ApplicationScoped
    @Named("scopedModel")
    public static class Model implements ChatModel {
        @Override
        public ChatResponse doChat(ChatRequest request) {
            return ChatResponse.builder().aiMessage(AiMessage.from("written")).build();
        }
    }

    @RegisterSimpleAgent(
            name = "scopedWriter",
            chatModelName = "scopedModel",
            chatMemoryProviderName = "scopedMemories",
            outputKey = "text")
    public interface Writer {
        @Agent
        @UserMessage("Write about {{topic}}")
        String write(@MemoryId Object memoryId, @V("topic") String topic);
    }

    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = {"visits", "scopedWriter"},
            outputKey = "visits")
    public interface RequestAgent {
        int visit(@V("topic") String topic);
    }

    @Inject
    RequestAgent agent;

    @Inject
    Memories memories;

    @Inject
    RequestContextController requests;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(
                    Visits.class, Memories.class, Model.class, Writer.class, RequestAgent.class)
            .build();

    @Test
    void agenticScopeAndChatMemoriesLiveAsLongAsTheRequest() {
        request(() -> {
            assertEquals(1, agent.visit("cdi"));
            assertEquals(2, agent.visit("cdi"));
            assertEquals(1, memories.byId().size(), "one chat memory for the request");
            assertFalse(memories.byId().values().iterator().next().messages().isEmpty());
        });
        assertTrue(memories.byId().values().stream().allMatch(m -> m.messages().isEmpty()), "deleted with the request");

        request(() -> assertEquals(1, agent.visit("cdi")));
        assertEquals(2, memories.byId().size(), "another request, another chat memory");
    }

    private void request(Runnable body) {
        requests.activate();
        try {
            body.run();
        } finally {
            requests.deactivate();
        }
    }
}
