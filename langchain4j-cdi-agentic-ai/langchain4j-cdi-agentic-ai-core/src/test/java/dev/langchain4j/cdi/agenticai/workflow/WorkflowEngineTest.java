package dev.langchain4j.cdi.agenticai.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadataReader;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Result;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.UnsatisfiedResolutionException;
import jakarta.enterprise.inject.spi.AfterBeanDiscovery;
import jakarta.enterprise.inject.spi.AnnotatedParameter;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.enterprise.inject.spi.InjectionPoint;
import jakarta.inject.Inject;
import jakarta.inject.Qualifier;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InterceptorBinding;
import jakarta.interceptor.InvocationContext;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The engine on Weld, with the context registered and nothing else: the workflows are started by calling the engine,
 * the way the observers of the CDI extensions do.
 */
class WorkflowEngineTest {

    // ------------------------------------------------------------------ infrastructure

    public static class WorkflowScopeExtension implements Extension {
        void registerContext(@Observes AfterBeanDiscovery afterBeanDiscovery) {
            afterBeanDiscovery.addContext(new WorkflowContext());
        }
    }

    @ApplicationScoped
    static class Trace {
        private final List<String> entries = Collections.synchronizedList(new ArrayList<>());

        void add(String entry) {
            entries.add(entry);
        }

        List<String> entries() {
            return List.copyOf(entries);
        }
    }

    /** Lets a phase start another workflow, as a phase that fires an event does. */
    @ApplicationScoped
    static class Engines {
        private WorkflowEngine engine;

        void use(WorkflowEngine engine) {
            this.engine = engine;
        }

        WorkflowState run(Class<?> agentClass, Object event) {
            return engine.run(AgentMetadataReader.read(agentClass), event);
        }
    }

    @InterceptorBinding
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.METHOD})
    @interface Traced {}

    @Traced
    @Interceptor
    @Priority(Interceptor.Priority.APPLICATION)
    static class TracedInterceptor {
        @Inject
        Trace trace;

        @AroundInvoke
        Object around(InvocationContext context) throws Exception {
            trace.add("before:" + context.getMethod().getName());
            try {
                return context.proceed();
            } finally {
                trace.add("after:" + context.getMethod().getName());
            }
        }
    }

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.PARAMETER, ElementType.FIELD})
    @interface Special {}

    private WeldContainer container;
    private WorkflowEngine engine;
    private Trace trace;

    @BeforeEach
    void startContainer() {
        container = new Weld()
                .disableDiscovery()
                .addExtension(new WorkflowScopeExtension())
                .addBeanClasses(
                        Trace.class,
                        Engines.class,
                        TracedInterceptor.class,
                        Scratchpad.class,
                        Helper.class,
                        SpecialHelper.class,
                        DependentHelper.class,
                        StubModel.class,
                        PipelineAgent.class,
                        StoppingAgent.class,
                        MostRecentAgent.class,
                        HandlerAgent.class,
                        ThrowingAgent.class,
                        InterceptedAgent.class,
                        LifecycleAgent.class,
                        SingletonAgent.class,
                        OuterAgent.class,
                        InnerAgent.class,
                        ConcurrentAgent.class,
                        BeansAgent.class,
                        UnresolvableAgent.class,
                        ValidatedAgent.class,
                        ValidationHandlingAgent.class,
                        PrivateAgent.class,
                        IfExistsAgent.class,
                        ConversationAgent.class,
                        QualifiedAgent.class,
                        CatchAllAgent.class,
                        FailsLateAgent.class,
                        Labellers.class,
                        InjectionPointAgent.class,
                        GenericsAgent.class,
                        FailingWithDependentAgent.class,
                        VoidDecisionAgent.class)
                .initialize();
        engine = new WorkflowEngine(container.getBeanManager());
        container.select(Engines.class).get().use(engine);
        trace = container.select(Trace.class).get();
        LifecycleAgent.CREATED.set(0);
        LifecycleAgent.DESTROYED.set(0);
        Scratchpad.CREATED.set(0);
        Scratchpad.DESTROYED.set(0);
        DependentHelper.DESTROYED.set(0);
    }

    @AfterEach
    void stopContainer() {
        engine.close();
        container.close();
    }

    private WorkflowState run(Class<?> agentClass, Object event) {
        AgentMetadata metadata = AgentMetadataReader.read(agentClass);
        assertThat(metadata.errors()).isEmpty();
        return engine.run(metadata, event);
    }

    // ------------------------------------------------------------------ order and data

    record Order(String id) {}

    record Parsed(String text) {}

    record Approved(String by) {}

    @Agent
    @WorkflowScoped
    static class PipelineAgent {
        @Inject
        Trace trace;

        @Outcome
        void finish(Order order, String summary, Approved approved) {
            trace.add("finish:" + order.id() + ":" + summary + ":" + approved.by());
        }

        @Decision
        Result check(Order order, Parsed parsed) {
            trace.add("check:" + parsed.text());
            return new Result(true, new Approved("reviewer"));
        }

        @Action
        String act(Parsed parsed, Approved approved, Result result) {
            trace.add("act:" + parsed.text() + ":" + approved.by() + ":" + result.success());
            return "summary";
        }

        @Trigger
        Parsed onOrder(Order order) {
            trace.add("trigger:" + order.id());
            return new Parsed("parsed-" + order.id());
        }
    }

    @Test
    void thePhasesRunInOrderAndReceiveTheEventAndTheEarlierResults() {
        WorkflowState state = run(PipelineAgent.class, new Order("42"));

        assertThat(trace.entries())
                .containsExactly(
                        "trigger:42", "check:parsed-42", "act:parsed-42:reviewer:true", "finish:42:summary:reviewer");
        assertThat(state.completed()).isTrue();
        assertThat(state.event()).isEqualTo(new Order("42"));
        assertThat(state.results())
                .containsExactly(
                        new Parsed("parsed-42"),
                        new Result(true, new Approved("reviewer")),
                        new Approved("reviewer"),
                        "summary");
        assertThat(state.lastResult()).contains("summary");
    }

    record Stop(String how) {}

    @Agent
    @ApplicationScoped
    static class StoppingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onStop(Stop stop) {
            trace.add("trigger");
        }

        @Decision
        Object decide(Stop stop) {
            trace.add("decide");
            return switch (stop.how()) {
                case "false" -> Boolean.FALSE;
                case "result" -> new Result(false, "refused");
                case "null" -> null;
                case "true" -> Boolean.TRUE;
                default -> "go on";
            };
        }

        @Action
        void act() {
            trace.add("act");
        }

        @Outcome
        void finish() {
            trace.add("finish");
        }
    }

    @Test
    void aDecisionStopsTheWorkflowWithFalseAFailedResultOrNull() {
        for (String how : List.of("false", "result", "null")) {
            WorkflowState state = run(StoppingAgent.class, new Stop(how));

            assertThat(state.completed()).as(how).isFalse();
            assertThat(state.status()).as(how).isEqualTo(WorkflowState.Status.STOPPED);
        }

        assertThat(trace.entries()).containsExactly("trigger", "decide", "trigger", "decide", "trigger", "decide");
    }

    @Test
    void theResultThatStoppedTheWorkflowIsKeptForTheCaller() {
        assertThat(run(StoppingAgent.class, new Stop("result")).results())
                .containsExactly(new Result(false, "refused"), "refused");
        assertThat(run(StoppingAgent.class, new Stop("false")).results()).isEmpty();
    }

    @Test
    void aWorkflowNeedsAnEvent() {
        assertThatThrownBy(() -> engine.run(AgentMetadataReader.read(StoppingAgent.class), null))
                .isInstanceOf(NullPointerException.class);
        assertThat(WorkflowContext.currentRun()).isEmpty();
    }

    @Test
    void aDecisionLetsTheWorkflowGoOnWithTrueOrAnyOtherValue() {
        WorkflowState withTrue = run(StoppingAgent.class, new Stop("true"));
        WorkflowState withValue = run(StoppingAgent.class, new Stop("value"));

        assertThat(trace.entries())
                .containsExactly("trigger", "decide", "act", "finish", "trigger", "decide", "act", "finish");
        assertThat(withTrue.completed()).isTrue();
        // A boolean only steers the workflow: it is not a result
        assertThat(withTrue.results()).isEmpty();
        assertThat(withValue.results()).containsExactly("go on");
    }

    @Agent
    @ApplicationScoped
    static class VoidDecisionAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(Order order) {}

        @Decision
        void decide() {
            trace.add("decide");
        }

        @Outcome
        void finish() {
            trace.add("finish");
        }
    }

    @Test
    void aDecisionThatReturnsNothingDoesNotStopTheWorkflow() {
        assertThat(run(VoidDecisionAgent.class, new Order("1")).completed()).isTrue();
        assertThat(trace.entries()).containsExactly("decide", "finish");
    }

    @Agent
    @ApplicationScoped
    static class MostRecentAgent {
        @Inject
        Trace trace;

        @Trigger
        String onOrder(Order order) {
            return "from trigger";
        }

        @Action
        String first(String text) {
            trace.add("first:" + text);
            return "from first";
        }

        @Action
        void second(String text) {
            trace.add("second:" + text);
        }
    }

    @Test
    void theMostRecentValueOfATypeIsTheOneAPhaseReceives() {
        run(MostRecentAgent.class, new Order("1"));

        assertThat(trace.entries()).containsExactly("first:from trigger", "second:from first");
    }

    // ------------------------------------------------------------------ exceptions

    static class DomainException extends RuntimeException {
        DomainException(String message) {
            super(message);
        }
    }

    static class SpecificException extends DomainException {
        SpecificException(String message) {
            super(message);
        }
    }

    static class VerySpecificException extends SpecificException {
        VerySpecificException(String message) {
            super(message);
        }
    }

    record Failure(String at, RuntimeException exception, boolean handlerFails) {}

    @Agent
    @ApplicationScoped
    static class HandlerAgent {
        @Inject
        Trace trace;

        private Throwable handled;

        Throwable handled() {
            return handled;
        }

        @Trigger
        void onFailure(Failure failure) {
            step("trigger", failure);
        }

        @Decision
        boolean decide(Failure failure) {
            step("decide", failure);
            return true;
        }

        @Action
        String act(Failure failure) {
            step("act", failure);
            return "acted";
        }

        @Outcome
        void finish(Failure failure) {
            step("finish", failure);
        }

        private void step(String name, Failure failure) {
            trace.add(name);
            if (name.equals(failure.at())) {
                throw failure.exception();
            }
        }

        @OnException
        void onState(IllegalStateException e) {
            trace.add("onState");
        }

        @OnException
        void onDomain(DomainException e, Failure failure) {
            trace.add("onDomain");
            handled = e;
            if (failure.handlerFails()) {
                throw new IllegalStateException("the handler failed");
            }
        }

        @OnException
        void onSpecific(SpecificException e) {
            trace.add("onSpecific");
            handled = e;
        }
    }

    @Test
    void aHandledFailureLetsTheWorkflowGoOnWithTheNextPhase() {
        DomainException thrown = new DomainException("boom");

        WorkflowState state = run(HandlerAgent.class, new Failure("act", thrown, false));

        assertThat(trace.entries()).containsExactly("trigger", "decide", "act", "onDomain", "finish");
        assertThat(container.select(HandlerAgent.class).get().handled()).isSameAs(thrown);
        assertThat(state.completed()).isTrue();
        assertThat(state.results()).isEmpty();
    }

    @Test
    void aHandledFailureOfTheTriggerOrOfADecisionLetsTheWorkflowGoOnToo() {
        run(HandlerAgent.class, new Failure("trigger", new DomainException("boom"), false));
        run(HandlerAgent.class, new Failure("decide", new DomainException("boom"), false));

        assertThat(trace.entries())
                .containsExactly(
                        "trigger",
                        "onDomain",
                        "decide",
                        "act",
                        "finish",
                        "trigger",
                        "decide",
                        "onDomain",
                        "act",
                        "finish");
    }

    @Test
    void theMostSpecificHandlerIsChosen() {
        run(HandlerAgent.class, new Failure("act", new SpecificException("boom"), false));

        assertThat(trace.entries()).containsExactly("trigger", "decide", "act", "onSpecific", "finish");
    }

    @Test
    void anExceptionWithoutHandlerOfItsOwnGoesToTheHandlerOfItsNearestSupertype() {
        run(HandlerAgent.class, new Failure("act", new VerySpecificException("boom"), false));

        assertThat(trace.entries()).containsExactly("trigger", "decide", "act", "onSpecific", "finish");
    }

    @Test
    void whatAHandlerThrowsIsNotHandledAndEndsTheWorkflow() {
        Throwable failure =
                catchThrowable(() -> run(HandlerAgent.class, new Failure("act", new DomainException("boom"), true)));

        assertThat(failure).isInstanceOf(WorkflowFailedException.class);
        assertThat(failure.getCause()).isInstanceOf(IllegalStateException.class).hasMessage("the handler failed");
        // What the handler was handling is not lost
        assertThat(failure.getCause().getSuppressed()).hasSize(1);
        assertThat(failure.getCause().getSuppressed()[0]).isInstanceOf(DomainException.class);
        // onState, which handles IllegalStateException, is not invoked for the exception of a handler
        assertThat(trace.entries()).containsExactly("trigger", "decide", "act", "onDomain");
    }

    @Test
    void aFailureOfTheOutcomeIsHandledLikeAnyOther() {
        WorkflowState state = run(HandlerAgent.class, new Failure("finish", new DomainException("boom"), false));

        assertThat(trace.entries()).containsExactly("trigger", "decide", "act", "finish", "onDomain");
        assertThat(state.completed()).isTrue();
    }

    record Thrown(Throwable throwable) {}

    @Agent
    @ApplicationScoped
    static class ThrowingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onThrown(Thrown thrown) {}

        @Action
        void act(Thrown thrown) throws Throwable {
            throw thrown.throwable();
        }

        @Outcome
        void finish() {
            trace.add("finish");
        }
    }

    @Test
    void anUnhandledExceptionEndsTheWorkflowAsAFailureCausedByIt() {
        RuntimeException unchecked = new DomainException("unchecked");
        Exception checked = new Exception("checked");

        assertThatThrownBy(() -> run(ThrowingAgent.class, new Thrown(unchecked)))
                .isInstanceOf(WorkflowFailedException.class)
                .cause()
                .isSameAs(unchecked);
        assertThatThrownBy(() -> run(ThrowingAgent.class, new Thrown(checked)))
                .isInstanceOf(WorkflowFailedException.class)
                .cause()
                .isSameAs(checked);
        assertThat(trace.entries()).isEmpty();
    }

    @Test
    void anErrorIsNotWrapped() {
        AssertionError error = new AssertionError("error");

        assertThatThrownBy(() -> run(ThrowingAgent.class, new Thrown(error))).isSameAs(error);
        assertThat(WorkflowContext.currentRun()).isEmpty();
    }

    // ------------------------------------------------------------------ interceptors

    @Agent
    @ApplicationScoped
    @Traced
    static class InterceptedAgent {
        @Inject
        Trace trace;

        @Trigger
        public void onOrder(Order order) {
            trace.add("trigger");
        }

        @Action
        public void act() {
            trace.add("act");
            throw new DomainException("boom");
        }

        @Outcome
        void finish() {
            trace.add("finish");
        }

        @OnException
        void onDomain(DomainException e) {
            trace.add("handler");
        }
    }

    @Test
    void theInterceptorsOfTheAgentApplyToEveryPhase() {
        run(InterceptedAgent.class, new Order("1"));

        assertThat(trace.entries())
                .containsExactly(
                        "before:onOrder",
                        "trigger",
                        "after:onOrder",
                        "before:act",
                        "act",
                        "after:act",
                        "before:onDomain",
                        "handler",
                        "after:onDomain",
                        "before:finish",
                        "finish",
                        "after:finish");
    }

    // ------------------------------------------------------------------ workflow scope

    @WorkflowScoped
    static class Scratchpad {
        static final AtomicInteger CREATED = new AtomicInteger();
        static final AtomicInteger DESTROYED = new AtomicInteger();

        private final String id = UUID.randomUUID().toString();
        private String note;

        @PostConstruct
        void created() {
            CREATED.incrementAndGet();
        }

        @PreDestroy
        void destroyed() {
            DESTROYED.incrementAndGet();
        }

        String id() {
            return id;
        }

        String note() {
            return note;
        }

        void note(String note) {
            this.note = note;
        }
    }

    @Agent
    @WorkflowScoped
    static class LifecycleAgent {
        static final AtomicInteger CREATED = new AtomicInteger();
        static final AtomicInteger DESTROYED = new AtomicInteger();

        @Inject
        Trace trace;

        @Inject
        Scratchpad scratchpad;

        private int phases;

        @PostConstruct
        void created() {
            CREATED.incrementAndGet();
        }

        @PreDestroy
        void destroyed() {
            DESTROYED.incrementAndGet();
            // The other workflow-scoped beans are still there
            trace.add("destroyed with note " + scratchpad.note());
        }

        @Trigger
        void onOrder(Order order) {
            phases++;
            scratchpad.note("note of " + order.id());
        }

        @Action
        void act(Order order) {
            phases++;
            trace.add("scratchpad " + scratchpad.id() + " " + scratchpad.note());
            if (order.id().equals("fail")) {
                throw new DomainException("boom");
            }
        }

        @Outcome
        void finish() {
            phases++;
            trace.add("phases on this instance: " + phases);
        }
    }

    @Test
    void aWorkflowScopedAgentLivesForOneRun() {
        run(LifecycleAgent.class, new Order("a"));
        run(LifecycleAgent.class, new Order("b"));

        assertThat(LifecycleAgent.CREATED).hasValue(2);
        assertThat(LifecycleAgent.DESTROYED).hasValue(2);
        assertThat(Scratchpad.CREATED).hasValue(2);
        assertThat(Scratchpad.DESTROYED).hasValue(2);
        List<String> entries = trace.entries();
        assertThat(entries).hasSize(6);
        assertThat(entries.get(0)).startsWith("scratchpad ").endsWith(" note of a");
        assertThat(entries.get(1)).isEqualTo("phases on this instance: 3");
        assertThat(entries.get(2)).isEqualTo("destroyed with note note of a");
        assertThat(entries.get(3)).startsWith("scratchpad ").endsWith(" note of b");
        // Each run has its own instances of the other workflow-scoped beans as well
        assertThat(entries.get(3).split(" ")[1]).isNotEqualTo(entries.get(0).split(" ")[1]);
    }

    @Test
    void theInstancesOfARunAreDestroyedWhenItFails() {
        assertThatThrownBy(() -> run(LifecycleAgent.class, new Order("fail")))
                .isInstanceOf(WorkflowFailedException.class);

        assertThat(LifecycleAgent.CREATED).hasValue(1);
        assertThat(LifecycleAgent.DESTROYED).hasValue(1);
        assertThat(WorkflowContext.currentRun()).isEmpty();
    }

    @Test
    void theWorkflowScopeIsNotActiveOutsideARun() {
        Scratchpad scratchpad = container.select(Scratchpad.class).get();

        assertThatThrownBy(scratchpad::id).isInstanceOf(ContextNotActiveException.class);
        assertThatThrownBy(() -> container.getBeanManager().getContext(WorkflowScoped.class))
                .isInstanceOf(ContextNotActiveException.class);
    }

    @Agent
    @ApplicationScoped
    static class SingletonAgent {
        @Inject
        Trace trace;

        @Inject
        Scratchpad scratchpad;

        private final String instance = UUID.randomUUID().toString();

        @Trigger
        String onOrder(Order order) {
            return "result of " + order.id();
        }

        @Outcome
        void finish(String result) {
            trace.add(instance + "|" + scratchpad.id() + "|" + result);
        }
    }

    @Test
    void anApplicationScopedAgentIsSharedButEachRunHasItsOwnStateAndWorkflowScope() {
        run(SingletonAgent.class, new Order("a"));
        run(SingletonAgent.class, new Order("b"));

        String[] first = trace.entries().get(0).split("\\|");
        String[] second = trace.entries().get(1).split("\\|");
        assertThat(first[0]).isEqualTo(second[0]);
        assertThat(first[1]).isNotEqualTo(second[1]);
        assertThat(first[2]).isEqualTo("result of a");
        assertThat(second[2]).isEqualTo("result of b");
    }

    // ------------------------------------------------------------------ nested and concurrent runs

    record Inner(String id) {}

    @Agent
    @WorkflowScoped
    static class OuterAgent {
        @Inject
        Trace trace;

        @Inject
        Engines engines;

        @Inject
        Scratchpad scratchpad;

        @Trigger
        String onOrder(Order order) {
            scratchpad.note("outer");
            return "outer result";
        }

        @Action
        void act(Order order) {
            Object runBefore = WorkflowContext.currentRun().orElseThrow().id();
            WorkflowState inner = engines.run(InnerAgent.class, new Inner(order.id()));
            trace.add("inner completed: " + inner.completed() + ", returned "
                    + inner.lastResult().orElse(null));
            trace.add("same outer run: "
                    + runBefore.equals(
                            WorkflowContext.currentRun().orElseThrow().id()));
        }

        @Outcome
        void finish(String result) {
            trace.add("outer finish: " + result + ", note " + scratchpad.note());
        }
    }

    @Agent
    @WorkflowScoped
    static class InnerAgent {
        @Inject
        Trace trace;

        @Inject
        Scratchpad scratchpad;

        @Trigger
        String onInner(Inner inner) {
            trace.add("inner note: " + scratchpad.note());
            scratchpad.note("inner");
            return "inner result";
        }
    }

    @Test
    void aWorkflowStartedByAPhaseRunsToItsEndInARunOfItsOwn() {
        run(OuterAgent.class, new Order("1"));

        assertThat(trace.entries())
                .containsExactly(
                        "inner note: null",
                        "inner completed: true, returned inner result",
                        "same outer run: true",
                        "outer finish: outer result, note outer");
        // The scratchpad of the inner run and the one of the outer run
        assertThat(Scratchpad.CREATED).hasValue(2);
        assertThat(Scratchpad.DESTROYED).hasValue(2);
    }

    @Agent
    @ApplicationScoped
    static class ConcurrentAgent {
        static volatile CyclicBarrier barrier;

        @Inject
        Scratchpad scratchpad;

        @Trigger
        String onOrder(Order order) throws Exception {
            scratchpad.note(order.id());
            // Both workflows are in progress, on the same agent instance, before either goes on
            barrier.await(10, TimeUnit.SECONDS);
            return "result " + order.id();
        }

        @Action
        String act(Order order, String result) {
            return order.id() + "/" + result + "/" + scratchpad.note();
        }
    }

    @Test
    void workflowsRunningAtTheSameTimeDoNotSeeEachOther() throws Exception {
        ConcurrentAgent.barrier = new CyclicBarrier(2);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<WorkflowState> first = threads.submit(() -> run(ConcurrentAgent.class, new Order("a")));
            Future<WorkflowState> second = threads.submit(() -> run(ConcurrentAgent.class, new Order("b")));

            assertThat(first.get(20, TimeUnit.SECONDS).lastResult()).contains("a/result a/a");
            assertThat(second.get(20, TimeUnit.SECONDS).lastResult()).contains("b/result b/b");
        } finally {
            threads.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ CDI beans as parameters

    @ApplicationScoped
    static class Helper {
        String name() {
            return "default helper";
        }
    }

    @ApplicationScoped
    @Special
    static class SpecialHelper extends Helper {
        @Override
        String name() {
            return "special helper";
        }
    }

    @Dependent
    static class DependentHelper {
        static final AtomicInteger DESTROYED = new AtomicInteger();

        @PreDestroy
        void destroyed() {
            DESTROYED.incrementAndGet();
        }
    }

    @ApplicationScoped
    static class StubModel implements LargeLanguageModel {
        @Override
        public String query(String prompt) {
            return "answer to " + prompt;
        }

        @Override
        public <T> T query(String prompt, Class<T> resultType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T query(String prompt, Class<T> resultType, Object... parameters) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String query(String prompt, Object... parameters) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T unwrap(Class<T> implClass) {
            throw new UnsupportedOperationException();
        }
    }

    @Agent
    @ApplicationScoped
    static class BeansAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(Order order, LargeLanguageModel model) {
            trace.add(model.query(order.id()));
        }

        @Action
        void act(Helper helper, @Special Helper special, DependentHelper dependent) {
            trace.add(helper.name() + ", " + special.name() + ", destroyed so far: " + DependentHelper.DESTROYED.get());
        }

        @Outcome
        void finish() {
            trace.add("destroyed after the action: " + DependentHelper.DESTROYED.get());
        }
    }

    @Test
    void aParameterThatIsNeitherTheEventNorAResultIsACdiBean() {
        run(BeansAgent.class, new Order("42"));

        assertThat(trace.entries())
                .containsExactly(
                        "answer to 42",
                        "default helper, special helper, destroyed so far: 0",
                        "destroyed after the action: 1");
    }

    @Agent
    @ApplicationScoped
    static class UnresolvableAgent {
        @Trigger
        void onOrder(Order order) {}

        @Action
        void act(Parsed neverReturned) {}
    }

    @Test
    void aParameterThatNothingCanBeGivenToFailsThePhase() {
        assertThatThrownBy(() -> run(UnresolvableAgent.class, new Order("1")))
                .isInstanceOf(WorkflowFailedException.class)
                .cause()
                .isInstanceOf(UnsatisfiedResolutionException.class)
                .hasMessageContaining("Parameter 1 of")
                .hasMessageContaining("UnresolvableAgent.act")
                .hasMessageContaining("Parsed");
    }

    @Agent
    @ApplicationScoped
    static class FailsLateAgent {
        @Trigger
        String onOrder(Order order) {
            return "kept";
        }

        @Action
        void act() {
            throw new DomainException("boom");
        }
    }

    @Test
    void aFailedWorkflowStillTellsWhatItHadProduced() {
        WorkflowFailedException failure =
                (WorkflowFailedException) catchThrowable(() -> run(FailsLateAgent.class, new Order("1")));

        assertThat(failure.agentName()).isEqualTo("failsLateAgent");
        assertThat(failure.failure()).isInstanceOf(DomainException.class);
        WorkflowState state = failure.state().orElseThrow();
        assertThat(state.status()).isEqualTo(WorkflowState.Status.FAILED);
        assertThat(state.lastResult(String.class)).contains("kept");
    }

    static class Labeller {
        final String forWhom;

        Labeller(String forWhom) {
            this.forWhom = forWhom;
        }
    }

    @ApplicationScoped
    static class Labellers {
        @Produces
        @Dependent
        Labeller labeller(InjectionPoint injectionPoint) {
            return new Labeller(injectionPoint.getMember().getName() + "/"
                    + injectionPoint.getBean().getBeanClass().getSimpleName() + "/"
                    + ((AnnotatedParameter<?>) injectionPoint.getAnnotated()).getPosition());
        }
    }

    @Agent
    @ApplicationScoped
    static class InjectionPointAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order, Instance<Helper> helpers, Event<Parsed> events, Labeller labeller) {
            trace.add("instance: " + helpers.get().name());
            trace.add("event: " + (events != null));
            trace.add("injection point: " + labeller.forWhom);
        }
    }

    @Test
    void aParameterIsAnInjectionPointForTheContainer() {
        run(InjectionPointAgent.class, new Order("1"));

        assertThat(trace.entries())
                .containsExactly(
                        "instance: default helper", "event: true", "injection point: onOrder/InjectionPointAgent/3");
    }

    @Agent
    @ApplicationScoped
    static class GenericsAgent {
        @Inject
        Trace trace;

        @Trigger
        List<String> onOrder(Order order) {
            return List.of("a", "b");
        }

        @Action
        Map<String, Integer> count(List<String> names) {
            trace.add("names: " + names);
            return Map.of("a", 1);
        }

        @Action
        void wildcard(List<?> anything, Map<String, ? extends Number> counts) {
            trace.add("wildcard: " + anything + " " + counts);
        }

        @Outcome
        void finish(List<Order> orders) {
            trace.add("orders: " + orders);
        }
    }

    @Test
    void aValueDeclaredWithOtherTypeArgumentsIsNotGivenToAParameter() {
        assertThatThrownBy(() -> run(GenericsAgent.class, new Order("1")))
                .isInstanceOf(WorkflowFailedException.class)
                .cause()
                .isInstanceOf(UnsatisfiedResolutionException.class)
                .hasMessageContaining("java.util.List<" + Order.class.getName() + ">");
        assertThat(trace.entries()).containsExactly("names: [a, b]", "wildcard: [a, b] {a=1}");
    }

    @Agent
    @ApplicationScoped
    static class CatchAllAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(Order order) {}

        @Action
        void act(Parsed neverReturned) {
            trace.add("act");
        }

        @Action
        void failing(DependentHelper dependent) {
            throw new DomainException("boom");
        }

        @Outcome
        void finish() {
            trace.add("finish");
        }

        @OnException
        void onAnything(Exception e) {
            trace.add("handled " + e.getClass().getSimpleName());
        }
    }

    @Test
    void aPhaseThatCannotBeInvokedIsNotAFailureTheHandlersCanHide() {
        assertThatThrownBy(() -> run(CatchAllAgent.class, new Order("1")))
                .isInstanceOf(WorkflowFailedException.class)
                .cause()
                .isInstanceOf(UnsatisfiedResolutionException.class);
        assertThat(trace.entries()).isEmpty();
    }

    @Agent
    @ApplicationScoped
    static class FailingWithDependentAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(Order order) {}

        @Action
        void act(DependentHelper dependent) {
            throw new DomainException("boom");
        }

        @OnException
        void onDomain(DomainException e) {
            trace.add("destroyed when handled: " + DependentHelper.DESTROYED.get());
        }
    }

    @Test
    void theDependentBeansOfAPhaseAreReleasedWhenItFails() {
        run(FailingWithDependentAgent.class, new Order("1"));

        assertThat(trace.entries()).containsExactly("destroyed when handled: 1");
    }

    @Agent
    @ApplicationScoped
    @Special
    static class QualifiedAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(Order order) {
            trace.add("qualified agent");
        }
    }

    @Test
    void theBeanOfAnAgentIsFoundWhateverItsQualifiers() {
        run(QualifiedAgent.class, new Order("1"));

        assertThat(trace.entries()).containsExactly("qualified agent");
    }

    @Test
    void aClassThatIsNotABeanCannotRun() {
        @Agent
        class NotABean {
            @Trigger
            void onOrder(Order order) {}
        }

        assertThatThrownBy(() -> engine.run(AgentMetadataReader.read(NotABean.class), new Order("1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("NotABean")
                .hasMessageContaining("not a bean");
    }

    @Test
    void anInvalidAgentCannotRun() {
        @Agent
        class NoTrigger {}

        assertThatThrownBy(() -> engine.run(AgentMetadataReader.read(NoTrigger.class), new Order("1")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no @Trigger");
    }

    // ------------------------------------------------------------------ validation

    public record Customer(@NotBlank String name) {}

    @Agent
    @ApplicationScoped
    static class ValidatedAgent {
        @Inject
        Trace trace;

        @Trigger
        void onCustomer(@Valid Customer customer) {
            trace.add("trigger:" + customer.name());
        }
    }

    @Test
    void theParametersOfAPhaseAreValidated() {
        run(ValidatedAgent.class, new Customer("Alice"));

        assertThatThrownBy(() -> run(ValidatedAgent.class, new Customer(" ")))
                .isInstanceOf(WorkflowFailedException.class)
                .cause()
                .isInstanceOf(ConstraintViolationException.class);
        assertThat(trace.entries()).containsExactly("trigger:Alice");
    }

    @Agent
    @ApplicationScoped
    static class ValidationHandlingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onCustomer(@Valid Customer customer) {
            trace.add("trigger");
        }

        @Outcome
        void finish() {
            trace.add("finish");
        }

        @OnException
        void onViolation(ConstraintViolationException e) {
            trace.add("violations: " + e.getConstraintViolations().size());
        }
    }

    @Test
    void aViolationIsAFailureOfThePhaseThatAHandlerCanTakeCareOf() {
        run(ValidationHandlingAgent.class, new Customer(""));

        assertThat(trace.entries()).containsExactly("violations: 1", "finish");
    }

    // ------------------------------------------------------------------ methods that are not public

    @Agent
    @ApplicationScoped
    static class PrivateAgent {
        @Inject
        Trace trace;

        private String state;

        @PostConstruct
        void init() {
            state = "initialised";
        }

        @Trigger
        private void onOrder(Order order) {
            // On a client proxy the fields would be null
            trace.add("private trigger, " + state);
        }

        @Action
        protected void act() {
            trace.add("protected action, " + state);
        }
    }

    @Test
    void phasesThatAreNotPublicRunOnTheInstanceOfTheAgent() {
        run(PrivateAgent.class, new Order("1"));

        assertThat(trace.entries()).containsExactly("private trigger, initialised", "protected action, initialised");
    }

    // ------------------------------------------------------------------ reception

    @Agent
    @ApplicationScoped
    static class IfExistsAgent {
        @Inject
        Trace trace;

        void touch() {}

        @Trigger
        void onInner(@Observes(notifyObserver = Reception.IF_EXISTS) Inner inner) {
            trace.add("triggered " + inner.id());
        }
    }

    @Test
    void aConditionalTriggerOnlyRunsWhenTheAgentAlreadyExists() {
        WorkflowState skipped = run(IfExistsAgent.class, new Inner("early"));
        container.select(IfExistsAgent.class).get().touch();
        WorkflowState ran = run(IfExistsAgent.class, new Inner("late"));

        assertThat(skipped.completed()).isFalse();
        assertThat(skipped.status()).isEqualTo(WorkflowState.Status.SKIPPED);
        assertThat(ran.status()).isEqualTo(WorkflowState.Status.COMPLETED);
        assertThat(ran.completed()).isTrue();
        assertThat(trace.entries()).containsExactly("triggered late");
    }

    // ------------------------------------------------------------------ conversation

    @Agent
    @ApplicationScoped
    static class ConversationAgent {
        static final AtomicInteger MEMORIES = new AtomicInteger();

        @Trigger
        ChatMemory onOrder(Order order) {
            return memory();
        }

        @Action
        Boolean sameMemory(ChatMemory first) {
            return first == memory();
        }

        @Action
        Object runId() {
            return new WorkflowConversationSource().runId().orElseThrow();
        }

        private static ChatMemory memory() {
            return new WorkflowConversationSource()
                    .chatMemory(() -> {
                        MEMORIES.incrementAndGet();
                        return MessageWindowChatMemory.withMaxMessages(10);
                    })
                    .orElseThrow();
        }
    }

    @Test
    void aRunKeepsOneConversationCreatedOnDemand() {
        ConversationAgent.MEMORIES.set(0);

        WorkflowState first = run(ConversationAgent.class, new Order("a"));
        WorkflowState second = run(ConversationAgent.class, new Order("b"));

        assertThat(ConversationAgent.MEMORIES).hasValue(2);
        assertThat(first.find(Boolean.class)).contains(true);
        assertThat(first.find(ChatMemory.class).orElseThrow())
                .isNotSameAs(second.find(ChatMemory.class).orElseThrow());
        assertThat(first.find(UUID.class).orElseThrow())
                .isNotEqualTo(second.find(UUID.class).orElseThrow());
        assertThat(new WorkflowConversationSource().agentClass()).isEmpty();
    }
}
