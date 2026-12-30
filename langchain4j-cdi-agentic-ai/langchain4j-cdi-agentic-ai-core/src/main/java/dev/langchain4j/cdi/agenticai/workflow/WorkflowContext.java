package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.context.spi.AlterableContext;
import jakarta.enterprise.context.spi.Contextual;
import jakarta.enterprise.context.spi.CreationalContext;
import java.lang.annotation.Annotation;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

/**
 * The CDI context of {@link WorkflowScoped}. It is active on a thread while a workflow runs on it, and holds one
 * instance of each workflow-scoped bean per {@link WorkflowRun}.
 *
 * <p>The runs of a thread form a stack: a phase may fire an event that triggers another agent, whose workflow then runs
 * to its end, in a run of its own, before the phase goes on.
 *
 * <p>The runs are held in static, per-thread state rather than in the context instance, because a build-compatible
 * extension registers the context by class and the container creates the instance: the workflow engine would have no
 * way to reach it. The thread holds nothing once its last run has ended. The state is thus that of the class: each
 * application is to have its own copy of this module, as it does with the jars in its {@code WEB-INF/lib}. Two
 * applications sharing the class would see each other's runs when one calls the other on the same thread.
 *
 * <p>This class must stay non-final with a public constructor without parameters: Quarkus ArC generates a subclass of
 * it.
 */
public class WorkflowContext implements AlterableContext {

    private static final String NOT_ACTIVE = "No workflow is running on this thread: @WorkflowScoped beans exist only"
            + " while the workflow of an agent runs";

    private static final ThreadLocal<Deque<DefaultWorkflowRun>> RUNS = new ThreadLocal<>();

    /** Created by the portable extension, or by the container for a build-compatible extension. */
    public WorkflowContext() {}

    /**
     * Starts a run on the current thread, on top of the run in progress if there is one. Only the engine starts runs,
     * and it ends each of them in a {@code finally} block.
     *
     * @param agent the agent whose workflow starts
     * @param event the triggering event
     * @return the new run, which is the {@linkplain #currentRun() current run} until it {@linkplain #end ends}
     */
    static DefaultWorkflowRun begin(AgentMetadata agent, Object event) {
        Deque<DefaultWorkflowRun> runs = RUNS.get();
        if (runs == null) {
            runs = new ArrayDeque<>();
            RUNS.set(runs);
        }
        DefaultWorkflowRun run = new DefaultWorkflowRun(agent, event);
        runs.push(run);
        return run;
    }

    /**
     * Ends a run: destroys its workflow-scoped instances, while it is still the current run so that their
     * {@code @PreDestroy} methods can use the other workflow-scoped beans, then drops its conversation. The run that
     * was in progress when it began, if any, is current again.
     *
     * @param run the run to end, which must be the current one
     * @throws IllegalStateException when the run is not the current run of this thread
     */
    static void end(WorkflowRun run) {
        Deque<DefaultWorkflowRun> runs = RUNS.get();
        if (runs == null || runs.peek() != run) {
            throw new IllegalStateException("The workflow run to end is not the one in progress on this thread");
        }
        try {
            runs.peek().destroyInstances();
        } finally {
            runs.pop();
            if (runs.isEmpty()) {
                RUNS.remove();
            }
        }
    }

    /** @return the run in progress on the current thread, or empty when no workflow is running on it */
    public static Optional<WorkflowRun> currentRun() {
        return Optional.ofNullable(current());
    }

    private static DefaultWorkflowRun current() {
        Deque<DefaultWorkflowRun> runs = RUNS.get();
        return runs == null ? null : runs.peek();
    }

    private static DefaultWorkflowRun activeRun() {
        DefaultWorkflowRun run = current();
        if (run == null) {
            throw new ContextNotActiveException(NOT_ACTIVE);
        }
        return run;
    }

    @Override
    public Class<? extends Annotation> getScope() {
        return WorkflowScoped.class;
    }

    @Override
    public boolean isActive() {
        return current() != null;
    }

    @Override
    public <T> T get(Contextual<T> contextual, CreationalContext<T> creationalContext) {
        DefaultWorkflowRun run = activeRun();
        return creationalContext == null ? run.instance(contextual) : run.instance(contextual, creationalContext);
    }

    @Override
    public <T> T get(Contextual<T> contextual) {
        return activeRun().instance(contextual);
    }

    @Override
    public void destroy(Contextual<?> contextual) {
        activeRun().destroy(contextual);
    }
}
