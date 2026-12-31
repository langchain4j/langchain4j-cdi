package dev.langchain4j.cdi.core.portableextension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.AgenticScopeOwner;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.agentic.scope.AgenticScopeRegistry;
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
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.decision.Decide;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.SessionScoped;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.enterprise.inject.spi.ProcessSyntheticBean;
import jakarta.enterprise.util.AnnotationLiteral;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InterceptorBinding;
import jakarta.interceptor.InvocationContext;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks that the instance of a session-scoped agent, AI service or decision service can be passivated. */
@ExtendWith(WeldJunit5Extension.class)
class PassivableInstanceTest {

    @ApplicationScoped
    @Named("visits")
    public static class Visits {

        @Agent(name = "visits", description = "Counts the visits", outputKey = "visits")
        public int visit(AgenticScope scope, @V("fail") boolean fail) {
            if (fail) {
                throw new IllegalArgumentException("asked to fail");
            }
            return scope.readState("visits", 0) + 1;
        }
    }

    @RegisterSequenceAgent(scope = SessionScoped.class, subAgentNames = "visits", outputKey = "visits")
    public interface SessionAgent {
        int visit(@V("fail") boolean fail);
    }

    @RegisterSimpleAgent(scope = SessionScoped.class, name = "sessionStep")
    public interface SessionStep {
        @Agent(name = "sessionStep", description = "Answers", outputKey = "answer")
        @UserMessage("hello")
        String answer();
    }

    @RegisterSequenceAgent(scope = SessionScoped.class, subAgentNames = "sessionStep", outputKey = "answer")
    public interface SessionCaller {
        String answer();
    }

    @RegisterSequenceAgent(scope = SessionScoped.class, subAgentNames = "visits", outputKey = "visits")
    public interface InterceptedSessionAgent {
        int visit(@V("fail") boolean fail);
    }

    @ApplicationScoped
    public static class CountingChatModel implements ChatModel {

        @Override
        public ChatResponse doChat(ChatRequest request) {
            return ChatResponse.builder()
                    .aiMessage(AiMessage.from("messages=" + request.messages().size()))
                    .build();
        }
    }

    /** Creates a memory for each AI service that asks for one, which is then the only one to hold it. */
    @ApplicationScoped
    public static class Memories implements ChatMemoryProvider {

        @Override
        public ChatMemory get(Object memoryId) {
            return MessageWindowChatMemory.withMaxMessages(10);
        }
    }

    @RegisterAIService(scope = SessionScoped.class, chatMemoryProviderName = "#default")
    public interface SessionService {
        String chat(String message);
    }

    @RegisterAIService(scope = SessionScoped.class, chatMemoryProviderName = "#default")
    public interface InterceptedSessionService {
        String chat(String message);
    }

    @ApplicationScoped
    public static class RefusingDecisionModel implements DecisionModel {

        @Override
        public DecisionResponse doDecide(DecisionRequest request) {
            throw new IllegalStateException("asked to decide");
        }
    }

    @RegisterDecisionService(scope = SessionScoped.class)
    public interface SessionDecisions {

        @Decide("Is this spam?")
        boolean isSpam(@V("text") String text);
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
        static final AtomicInteger CREATED = new AtomicInteger();

        @Inject
        Resource resource;

        public CountedInterceptor() {
            CREATED.incrementAndGet();
        }

        @AroundInvoke
        Object count(InvocationContext context) throws Exception {
            CALLS.incrementAndGet();
            return context.proceed();
        }
    }

    /** Created after the other interceptor and its dependent object, and fails if it is asked to. */
    @Counted
    @Interceptor
    @Priority(2)
    public static class FailingInterceptor {
        static volatile boolean failing;

        public FailingInterceptor() {
            if (failing) {
                throw new IllegalStateException("asked to fail");
            }
        }

        @AroundInvoke
        Object proceed(InvocationContext context) throws Exception {
            return context.proceed();
        }
    }

    /** A dependent object of the interceptor: it is destroyed when the creational context of the bean is released. */
    @Dependent
    public static class Resource implements Serializable {
        static final AtomicInteger DESTROYED = new AtomicInteger();

        @PreDestroy
        void close() {
            DESTROYED.incrementAndGet();
        }
    }

    @RegisterAIService(scope = RequestScoped.class)
    public interface InterceptedRequestService {
        String chat(String message);
    }

    @RegisterSequenceAgent(scope = RequestScoped.class, subAgentNames = "visits", outputKey = "visits")
    public interface InterceptedRequestAgent {
        int visit(@V("fail") boolean fail);
    }

    @RegisterDecisionService(scope = RequestScoped.class)
    public interface InterceptedRequestDecisions {

        @Decide("Is this spam?")
        boolean isSpam(@V("text") String text);
    }

    @RegisterDecisionService(scope = SessionScoped.class)
    public interface InterceptedSessionDecisions {

        @Decide("Is this spam?")
        boolean isSpam(@V("text") String text);
    }

    public static class AddInterceptor implements Extension {
        void add(@Observes ProcessSyntheticBean<?> event) {
            if (Set.of(
                                    InterceptedSessionAgent.class,
                                    InterceptedSessionService.class,
                                    InterceptedSessionDecisions.class,
                                    InterceptedRequestAgent.class,
                                    InterceptedRequestService.class,
                                    InterceptedRequestDecisions.class)
                            .contains(event.getBean().getBeanClass())
                    && event.getBean() instanceof InterceptorBeanAttributes<?> bean) {
                bean.getInterceptorBindings().add(new Counted.Literal());
            }
        }
    }

    @WeldSetup
    WeldInitiator weld = WeldInitiator.from(WeldInitiator.createWeld()
                    .disableDiscovery()
                    .addExtensions(new LangChain4JAIServicePortableExtension(), new AddInterceptor())
                    .addBeanClasses(
                            Visits.class,
                            SessionAgent.class,
                            SessionStep.class,
                            SessionCaller.class,
                            InterceptedSessionAgent.class,
                            CountedInterceptor.class,
                            FailingInterceptor.class,
                            Resource.class,
                            InterceptedRequestAgent.class,
                            InterceptedRequestService.class,
                            InterceptedRequestDecisions.class,
                            InterceptedSessionDecisions.class,
                            CountingChatModel.class,
                            Memories.class,
                            SessionService.class,
                            InterceptedSessionService.class,
                            RefusingDecisionModel.class,
                            SessionDecisions.class))
            .activate(SessionScoped.class)
            .build();

    @BeforeEach
    void reset() {
        forgetEverything();
        CountedInterceptor.CALLS.set(0);
        FailingInterceptor.failing = false;
        Resource.DESTROYED.set(0);
    }

    @Test
    void anActivatedInstanceKeepsItsState() throws Exception {
        SessionAgent agent = create(SessionAgent.class);
        assertEquals(1, agent.visit(false));

        SessionAgent activated = passivate(agent);

        assertEquals(2, activated.visit(false));
        assertInstanceOf(AgenticScopeOwner.class, activated);
    }

    @Test
    void anInstanceActivatedAfterARestartStartsAfresh() throws Exception {
        SessionAgent agent = create(SessionAgent.class);
        assertEquals(1, agent.visit(false));

        SessionAgent activated = restart(agent);

        assertEquals(1, activated.visit(false));
        assertEquals(2, activated.visit(false));
        assertEquals(2 + 1, passivate(activated).visit(false));
        assertEquals(1, PassivableInstance.LIVE.size());
    }

    @Test
    void interceptorsApplyAfterAPassivationAndARestart() throws Exception {
        InterceptedSessionAgent agent = create(InterceptedSessionAgent.class);
        agent.visit(false);
        assertEquals(1, CountedInterceptor.CALLS.get());
        InterceptedSessionAgent activated = passivate(agent);
        assertEquals(2, activated.visit(false));
        assertEquals(2, CountedInterceptor.CALLS.get());
        assertEquals(1, restart(activated).visit(false));
        assertEquals(3, CountedInterceptor.CALLS.get());
    }

    @Test
    void destructionReleasesTheAgentOfAnActivatedInstance() throws Exception {
        InterceptedSessionAgent agent = create(InterceptedSessionAgent.class);
        agent.visit(false);
        AgenticScopeOwner owner = (AgenticScopeOwner) agent;
        assertEquals(1, owner.registry().getAllAgenticScopeKeysInMemory().size());

        destroy(InterceptedSessionAgent.class, passivate(agent));

        assertEquals(0, owner.registry().getAllAgenticScopeKeysInMemory().size());
        assertTrue(PassivableInstance.LIVE.isEmpty());
        // a call that comes too late registers nothing
        agent.visit(false);
        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    @Test
    void destructionAfterARestartCreatesNoAgent() throws Exception {
        SessionAgent activated = restart(create(SessionAgent.class));

        destroy(SessionAgent.class, activated);

        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    @Test
    void theExceptionOfTheAgentIsThrownAsItIs() {
        SessionAgent agent = create(SessionAgent.class);

        RuntimeException failure = assertThrows(RuntimeException.class, () -> agent.visit(true));

        Throwable root = failure;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        assertEquals("asked to fail", root.getMessage());
        assertTrue(failure.getClass().getName().startsWith("dev.langchain4j"), failure.toString());
    }

    @Test
    void anActivatedAiServiceKeepsItsChatMemoryUntilARestart() throws Exception {
        SessionService service = create(SessionService.class);
        assertEquals("messages=1", service.chat("hello"));

        SessionService activated = passivate(service);
        assertEquals("messages=3", activated.chat("hello"));

        SessionService restarted = restart(activated);
        assertEquals("messages=1", restarted.chat("hello"));
        assertEquals("messages=3", passivate(restarted).chat("hello"));

        destroy(SessionService.class, restarted);
        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    @Test
    void theInterceptorsOfAnAiServiceApplyAfterAPassivationAndARestart() throws Exception {
        InterceptedSessionService service = create(InterceptedSessionService.class);
        service.chat("hello");
        assertEquals(1, CountedInterceptor.CALLS.get());

        assertEquals("messages=3", passivate(service).chat("hello"));
        assertEquals(2, CountedInterceptor.CALLS.get());
        assertEquals("messages=1", restart(service).chat("hello"));
        assertEquals(3, CountedInterceptor.CALLS.get());
    }

    /** The keys are random: enough rounds for those of the agent and its sub-agent to meet in one bucket of the map. */
    @Test
    void anAgentIsActivatedWithItsSubAgentOfTheSameSession() throws Exception {
        SessionCaller caller = weld.select(SessionCaller.class).get();
        SessionStep step = weld.select(SessionStep.class).get();
        assertEquals("messages=1", caller.answer());
        assertEquals("messages=1", step.answer());

        for (int round = 0; round < 200; round++) {
            PassivableInstance.LIVE.clear();
            forgetTarget(SessionCaller.class);
            forgetTarget(SessionStep.class);
            assertEquals("messages=1", caller.answer(), "round " + round);
            assertEquals(2, PassivableInstance.LIVE.size());
        }
    }

    /** Puts the instance of the session in the state it has when it was read after a restart, under a new key. */
    private void forgetTarget(Class<?> type) throws Exception {
        Object instance = weld.getBeanManager().getContext(SessionScoped.class).get(bean(type));
        Object reference = Proxy.getInvocationHandler(instance);
        setField(reference, "live", null);
        setField(reference, "key", UUID.randomUUID().toString());
    }

    private static void setField(Object reference, String name, Object value) throws Exception {
        Field field = PassivableInstance.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(reference, value);
    }

    @Test
    void concurrentActivationCreatesOneTarget() throws Exception {
        InterceptedSessionService activated = restart(create(InterceptedSessionService.class));
        CountedInterceptor.CREATED.set(0);
        int threads = 12;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                calls.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return activated.toString();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> call : calls) {
                call.get(10, TimeUnit.SECONDS);
            }
            assertEquals(1, CountedInterceptor.CREATED.get());
        } finally {
            start.countDown();
            executor.shutdownNow();
            destroy(InterceptedSessionService.class, activated);
        }
    }

    @Test
    void copiesActivatedConcurrentlyShareOneTarget() throws Exception {
        int copies = 12;
        byte[] session = write(create(InterceptedSessionService.class));
        forgetEverything();
        List<InterceptedSessionService> services = new ArrayList<>();
        for (int i = 0; i < copies; i++) {
            services.add(read(session));
        }
        ExecutorService executor = Executors.newFixedThreadPool(copies);
        CyclicBarrier start = new CyclicBarrier(copies);
        try {
            List<Future<?>> calls = new ArrayList<>();
            for (InterceptedSessionService service : services) {
                calls.add(executor.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return service.toString();
                }));
            }
            for (Future<?> call : calls) {
                call.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(1, PassivableInstance.LIVE.size());
        Object live = PassivableInstance.LIVE.values().iterator().next();
        for (InterceptedSessionService service : services) {
            assertSame(live, targetOf(service));
        }
    }

    @Test
    void aCopyFirstCalledAfterTheDestructionRegistersNothing() throws Exception {
        byte[] session = write(create(SessionAgent.class));
        forgetEverything();
        SessionAgent used = read(session);
        SessionAgent stale = read(session);
        assertEquals(1, used.visit(false));

        destroy(SessionAgent.class, used);

        // it is the same reference, which still has the released object
        stale.visit(false);
        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    @Test
    void aCopyFirstCalledAfterTheDestructionOfAnUnusedOneRegistersNothing() throws Exception {
        byte[] session = write(create(SessionAgent.class));
        forgetEverything();
        SessionAgent destroyed = read(session);
        SessionAgent stale = read(session);

        destroy(SessionAgent.class, destroyed);

        assertThrows(IllegalStateException.class, () -> stale.visit(false));
        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    /** Whether the server still has the reference it used, or only the object of it. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aSessionBackFromAnotherServerDoesNotFindItsFormerObject(boolean referenceKept) throws Exception {
        InterceptedSessionAgent agent = create(InterceptedSessionAgent.class);
        assertEquals(1, agent.visit(false));
        assertEquals(2, agent.visit(false));
        AgenticScopeRegistry former = ((AgenticScopeOwner) agent).registry();
        assertEquals(1, former.getAllAgenticScopeKeysInMemory().size());
        byte[] session = write(agent);

        Server first = Server.leave(referenceKept);
        InterceptedSessionAgent elsewhere = read(session);
        assertEquals(1, elsewhere.visit(false));
        session = write(elsewhere);

        first.enter();
        InterceptedSessionAgent back = read(session);
        assertEquals(1, back.visit(false), "not the 3 of the object left here");
        assertEquals(1, Resource.DESTROYED.get(), "the object left here is destroyed");
        assertEquals(0, former.getAllAgenticScopeKeysInMemory().size());
        assertEquals(1, PassivableInstance.LIVE.size());
        destroy(InterceptedSessionAgent.class, back);
        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    @Test
    void aSessionBackFromAServerThatDidNotUseItKeepsItsObject() throws Exception {
        SessionAgent agent = create(SessionAgent.class);
        assertEquals(1, agent.visit(false));
        byte[] session = write(agent);

        Server first = Server.leave(true);
        session = write(read(session));

        first.enter();
        assertEquals(2, SessionAgent.class.cast(read(session)).visit(false));
    }

    /** A server may read again what it wrote before the object was created again. */
    @Test
    void anOlderCopyOfTheSessionFindsTheObjectCreatedSince() throws Exception {
        byte[] session = write(create(SessionAgent.class));
        forgetEverything();
        SessionAgent restarted = read(session);
        assertEquals(1, restarted.visit(false));

        assertEquals(2, SessionAgent.class.cast(read(session)).visit(false));
        PassivableInstance.REFERENCES.clear();
        assertEquals(3, SessionAgent.class.cast(read(session)).visit(false));
    }

    /** What a server has in memory while the test plays the part of another one. */
    private record Server(Map<Object, Object> live, Map<Object, Object> references) {

        static Server leave(boolean referencesKept) {
            Server server = new Server(
                    new HashMap<>(PassivableInstance.LIVE),
                    referencesKept ? new HashMap<>(PassivableInstance.REFERENCES) : Map.of());
            forgetEverything();
            return server;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        void enter() {
            forgetEverything();
            ((Map) PassivableInstance.LIVE).putAll(live);
            ((Map) PassivableInstance.REFERENCES).putAll(references);
        }
    }

    @ParameterizedTest
    @ValueSource(
            classes = {
                InterceptedRequestAgent.class,
                InterceptedRequestService.class,
                InterceptedRequestDecisions.class,
                InterceptedSessionAgent.class,
                InterceptedSessionService.class,
                InterceptedSessionDecisions.class
            })
    <T> void destructionReleasesTheDependentObjects(Class<T> type) {
        Bean<T> bean = bean(type);
        CreationalContext<T> context = weld.getBeanManager().createCreationalContext(bean);
        T instance = bean.create(context);
        assertEquals(0, Resource.DESTROYED.get());

        bean.destroy(instance, context);

        assertEquals(1, Resource.DESTROYED.get());
    }

    @ParameterizedTest
    @ValueSource(
            classes = {InterceptedSessionAgent.class, InterceptedSessionService.class, InterceptedSessionDecisions.class
            })
    <T> void destructionReleasesTheDependentObjectsAfterAPassivationOrARestart(Class<T> type) throws Exception {
        destroy(type, passivate(create(type)));
        assertEquals(1, Resource.DESTROYED.get());

        T restarted = restart(create(type));
        restarted.toString();
        destroy(type, restarted);
        assertEquals(2, Resource.DESTROYED.get());
    }

    @ParameterizedTest
    @ValueSource(
            classes = {InterceptedSessionAgent.class, InterceptedSessionService.class, InterceptedSessionDecisions.class
            })
    <T> void aFailedCreationReleasesTheDependentObjects(Class<T> type) throws Exception {
        T restarted = restart(create(type));
        FailingInterceptor.failing = true;

        assertThrows(RuntimeException.class, () -> create(type));
        assertEquals(1, Resource.DESTROYED.get());
        assertThrows(RuntimeException.class, restarted::toString);
        assertEquals(2, Resource.DESTROYED.get());
        assertTrue(PassivableInstance.LIVE.isEmpty());

        // the next call tries again
        FailingInterceptor.failing = false;
        restarted.toString();
        destroy(type, restarted);
        assertEquals(3, Resource.DESTROYED.get());
    }

    @Test
    void aDecisionServiceCanBePassivated() throws Exception {
        SessionDecisions decisions = create(SessionDecisions.class);

        for (SessionDecisions activated : List.of(passivate(decisions), restart(decisions))) {
            assertEquals(
                    "asked to decide",
                    assertThrows(IllegalStateException.class, () -> activated.isSpam("hello"))
                            .getMessage());
        }

        destroy(SessionDecisions.class, passivate(decisions));
        assertTrue(PassivableInstance.LIVE.isEmpty());
    }

    private <T> T create(Class<T> type) {
        Bean<T> bean = bean(type);
        return bean.create(weld.getBeanManager().createCreationalContext(bean));
    }

    private <T> void destroy(Class<T> type, T instance) {
        Bean<T> bean = bean(type);
        CreationalContext<T> context = weld.getBeanManager().createCreationalContext(bean);
        bean.destroy(instance, context);
    }

    @SuppressWarnings("unchecked")
    private <T> Bean<T> bean(Class<T> type) {
        return (Bean<T>) weld.getBeanManager().resolve(weld.getBeanManager().getBeans(type));
    }

    private static Object targetOf(Object instance) throws Exception {
        Field field = PassivableInstance.class.getDeclaredField("live");
        field.setAccessible(true);
        return field.get(Proxy.getInvocationHandler(instance));
    }

    /** Leaves the memory as it is in a server that was just started. */
    private static void forgetEverything() {
        PassivableInstance.LIVE.clear();
        PassivableInstance.REFERENCES.clear();
    }

    /** Writes the instance, and reads it in a server whose memory is empty. */
    private static <T> T restart(T instance) throws Exception {
        byte[] session = write(instance);
        forgetEverything();
        return read(session);
    }

    private static <T> T passivate(T instance) throws Exception {
        return read(write(instance));
    }

    private static byte[] write(Object instance) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(instance);
        }
        return bytes.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static <T> T read(byte[] bytes) throws Exception {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
            return (T) in.readObject();
        }
    }
}
