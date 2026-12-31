package dev.langchain4j.cdi.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.cdi.core.portableextension.InterceptorBeanAttributes;
import dev.langchain4j.cdi.core.portableextension.LangChain4JAIServicePortableExtension;
import dev.langchain4j.cdi.spi.RegisterAIService;
import dev.langchain4j.cdi.spi.RegisterDecisionService;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.decision.DecisionModel;
import dev.langchain4j.model.decision.request.DecisionRequest;
import dev.langchain4j.model.decision.response.DecisionResponse;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.decision.Decide;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.SessionScoped;
import jakarta.enterprise.context.control.RequestContextController;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.enterprise.inject.spi.ProcessSyntheticBean;
import jakarta.enterprise.util.AnnotationLiteral;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InterceptorBinding;
import jakarta.interceptor.InvocationContext;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks that the agentic scope of a request-scoped agent lives as long as the request. */
@ExtendWith(WeldJunit5Extension.class)
class AgentCdiScopeWeldTest {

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

    @InterceptorBinding
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Counted {
        class Literal extends AnnotationLiteral<Counted> implements Counted {}
    }

    @Counted
    @Interceptor
    @Priority(1)
    public static class CountedInterceptor {
        static final AtomicInteger CALLS = new AtomicInteger();

        @AroundInvoke
        Object count(InvocationContext context) throws Exception {
            CALLS.incrementAndGet();
            return context.proceed();
        }
    }

    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = {"visits", "scopedWriter"},
            outputKey = "visits")
    public interface InterceptedAgent {
        int visit(@V("topic") String topic);
    }

    // not public, and in another package than the proxy that calls their methods

    @RegisterSequenceAgent(scope = SessionScoped.class, subAgentNames = "visits", outputKey = "visits")
    interface PackagePrivateAgent {
        int visit();
    }

    @RegisterAIService(scope = SessionScoped.class, chatModelName = "scopedModel")
    interface PackagePrivateService {
        String chat(String message);
    }

    @RegisterDecisionService(scope = SessionScoped.class)
    interface PackagePrivateDecisions {
        @Decide("Is this spam?")
        boolean isSpam(@V("text") String text);
    }

    @ApplicationScoped
    public static class RefusingDecisionModel implements DecisionModel {
        @Override
        public DecisionResponse doDecide(DecisionRequest request) {
            throw new IllegalStateException("asked to decide");
        }
    }

    /** Binds the interceptor to the agent, as the fault tolerance extension does. */
    public static class BindingExtension implements Extension {
        <X> void bind(@Observes ProcessSyntheticBean<X> event) {
            if (event.getBean() instanceof InterceptorBeanAttributes<?> attributes
                    && event.getBean().getBeanClass() == InterceptedAgent.class) {
                attributes.getInterceptorBindings().add(new Counted.Literal());
            }
        }
    }

    @Inject
    RequestAgent agent;

    @Inject
    InterceptedAgent intercepted;

    @Inject
    Memories memories;

    @Inject
    RequestContextController requests;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(
                    LangChain4JAIServicePortableExtension.class,
                    BindingExtension.class,
                    CountedInterceptor.class,
                    InterceptedAgent.class,
                    Visits.class,
                    Memories.class,
                    Model.class,
                    Writer.class,
                    RequestAgent.class,
                    PackagePrivateAgent.class,
                    PackagePrivateService.class,
                    PackagePrivateDecisions.class,
                    RefusingDecisionModel.class)
            .activate(SessionScoped.class)
            .build();

    @Test
    void sessionScopedInterfacesCanBePackagePrivate() {
        PackagePrivateAgent visits = weld.select(PackagePrivateAgent.class).get();
        assertEquals(1, visits.visit());
        assertEquals(2, visits.visit());
        assertEquals("written", weld.select(PackagePrivateService.class).get().chat("hello"));
        PackagePrivateDecisions decisions =
                weld.select(PackagePrivateDecisions.class).get();
        assertEquals(
                "asked to decide",
                assertThrows(IllegalStateException.class, () -> decisions.isSpam("hello"))
                        .getMessage());
    }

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

    @Test
    void agenticScopeOfAnInterceptedAgentIsDeletedToo() {
        CountedInterceptor.CALLS.set(0);
        request(() -> {
            assertEquals(1, intercepted.visit("cdi"));
            assertEquals(2, intercepted.visit("cdi"));
            assertEquals(1, memories.byId().size());
        });

        assertEquals(2, CountedInterceptor.CALLS.get());
        assertTrue(memories.byId().values().stream().allMatch(m -> m.messages().isEmpty()));
        request(() -> assertEquals(1, intercepted.visit("cdi")));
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
