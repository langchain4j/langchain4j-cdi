package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.WorkflowState;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.memory.ChatMemory;
import java.util.function.Supplier;

/**
 * One execution of an agent's workflow, from its trigger to its termination. Each run has its own state, its own
 * {@code @WorkflowScoped} bean instances and its own conversation with the model, whatever the scope of the agent.
 *
 * <p>A run belongs to the thread it started on.
 */
public interface WorkflowRun {

    /** @return what identifies this run among those in progress; used as the memory id of the conversation */
    Object id();

    /** @return the agent whose workflow is running */
    AgentMetadata agent();

    /** @return the triggering event and the values returned by the phases so far */
    WorkflowState state();

    /**
     * The conversation of this run with the model. The run only keeps it: it is created by whoever asks first, and
     * dropped when the run ends.
     *
     * @param factory creates the memory when the run has none yet
     * @return the memory of this run
     */
    ChatMemory chatMemory(Supplier<ChatMemory> factory);
}
