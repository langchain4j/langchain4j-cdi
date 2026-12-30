package dev.langchain4j.cdi.agenticai.llm;

import dev.langchain4j.memory.ChatMemory;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * All that the {@code LargeLanguageModel} facade knows about workflows: which one is running on the current thread, and
 * where it keeps its conversation. Every method returns empty when the facade is used outside a workflow, and the query
 * is then stateless.
 */
public interface ConversationSource {

    /** @return what identifies the workflow run in progress on the current thread */
    Optional<Object> runId();

    /**
     * The conversation of the workflow run in progress on the current thread. It lives as long as the run: the run
     * holds it, the caller decides what kind of memory it is.
     *
     * @param factory creates the memory, the first time the run needs it
     * @return the memory of the run, or empty outside a workflow
     */
    Optional<ChatMemory> chatMemory(Supplier<ChatMemory> factory);

    /** @return the class of the agent whose workflow is running on the current thread */
    Optional<Class<?>> agentClass();
}
