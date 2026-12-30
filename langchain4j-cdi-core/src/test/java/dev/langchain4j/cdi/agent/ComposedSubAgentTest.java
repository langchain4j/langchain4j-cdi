package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.AgentExecutor;
import dev.langchain4j.agentic.internal.InternalAgent;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.cdi.spi.RegisterParallelAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Instance;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests the composed agents used as sub-agents, directly and behind a client proxy like the ones of ArC. */
class ComposedSubAgentTest {

    public static class Increment {

        @Agent(outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    // No name: LangChain4j gives the same one to all these sequences
    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"increment", "increment"},
            outputKey = "count")
    public interface Innermost {

        int run(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"innermost", "increment"},
            outputKey = "count")
    public interface Inner {

        int run(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"inner", "increment", "inner"},
            outputKey = "count")
    public interface Outer {

        int run(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"increment"},
            outputProviderName = "output",
            activationConditionName = "condition",
            outputKey = "result")
    public interface Scoped {

        String run(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"increment", "scoped"},
            outputKey = "result")
    public interface ScopedCaller {

        String run(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(subAgentNames = {"increment"})
    public interface Described {

        @Agent(value = "Counts", outputKey = "count")
        int increase(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterLoopAgent(
            subAgentNames = {"increment"},
            maxIterations = 2)
    public interface UnnamedLoop {

        Object run(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelAgent(subAgentNames = {"increment"})
    public interface UnnamedParallel {

        Object run(@V("count") int count);
    }

    /** Has what the client proxies of ArC have: the methods of the agent interface, and the access to the instance. */
    public static class ArcLikeProxy implements Scoped {

        private final Supplier<Object> context;

        ArcLikeProxy(Supplier<Object> context) {
            this.context = context;
        }

        public Object arc_contextualInstance() {
            return context.get();
        }

        @Override
        public String run(int count) {
            return ((Scoped) context.get()).run(count);
        }
    }

    @Test
    void nestedAgentsOfTheSameName_runAllTheirSubAgents() {
        Instance<Object> lookup = lookup();
        bind(lookup, "increment", new Increment());
        bind(lookup, "innermost", CommonAgentCreator.create(lookup, Innermost.class));
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer outer = CommonAgentCreator.create(lookup, Outer.class);

        // 3 for each inner sequence and 1 for the step between them
        assertEquals(7, outer.run(0));
        assertEquals(17, outer.run(10));
    }

    @Test
    void subAgentBehindAProxy_isTheOneOfTheCurrentContext() {
        Object[] current = {scoped("first", true)};
        ScopedCaller caller = callerOf(new ArcLikeProxy(() -> current[0]));

        assertEquals("first 2", caller.run(0));

        current[0] = scoped("second", true);
        assertEquals("second 2", caller.run(0));
    }

    @Test
    void activationConditionOfASubAgentBehindAProxy_isTheOneOfTheCurrentContext() {
        Object[] current = {scoped("first", true)};
        ScopedCaller caller = callerOf(new ArcLikeProxy(() -> current[0]));

        current[0] = scoped("second", false);

        assertEquals(null, caller.run(0));
    }

    @Test
    void callerIsCreatedWhileTheContextOfTheSubAgentIsNotActive() {
        Object[] current = {null};
        ScopedCaller caller = callerOf(new ArcLikeProxy(() -> {
            if (current[0] == null) {
                throw new ContextNotActiveException();
            }
            return current[0];
        }));

        assertThrows(ContextNotActiveException.class, () -> caller.run(0));

        current[0] = scoped("first", true);
        assertEquals("first 2", caller.run(0));

        // The condition was not known when the caller was created
        current[0] = scoped("second", false);
        assertEquals(null, caller.run(0));
    }

    @ParameterizedTest
    @ValueSource(classes = {Innermost.class, Described.class, UnnamedLoop.class, UnnamedParallel.class})
    void executorIsDescribedLikeTheAgent(Class<?> type) {
        Instance<Object> lookup = lookup();
        bind(lookup, "increment", new Increment());
        InternalAgent agent = (InternalAgent) CommonAgentCreator.create(lookup, type);

        AgentExecutor executor = (AgentExecutor) CommonAgentCreator.toAgentExecutor(agent);

        assertEquals(agent.name(), executor.name());
        assertEquals(agent.description() == null ? "" : agent.description(), executor.description());
        assertEquals(agent.outputKey() == null ? "" : agent.outputKey(), executor.outputKey());
    }

    @Test
    void failureToGetTheInstanceBehindAProxy_isReportedAsItIs() {
        IllegalArgumentException failure = new IllegalArgumentException("'itemsKey' is required");
        ArcLikeProxy proxy = new ArcLikeProxy(() -> {
            throw failure;
        });

        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> callerOf(proxy)));
    }

    private static ScopedCaller callerOf(Scoped scoped) {
        Instance<Object> lookup = lookup();
        bind(lookup, "increment", new Increment());
        bind(lookup, "scoped", scoped);
        return CommonAgentCreator.create(lookup, ScopedCaller.class);
    }

    private static Scoped scoped(String id, boolean active) {
        Instance<Object> lookup = lookup();
        Function<AgenticScope, Object> output = scope -> id + " " + scope.readState("count");
        Predicate<AgenticScope> condition = scope -> active;
        bind(lookup, "increment", new Increment());
        bind(lookup, "output", output);
        bind(lookup, "condition", condition);
        return CommonAgentCreator.create(lookup, Scoped.class);
    }
}
