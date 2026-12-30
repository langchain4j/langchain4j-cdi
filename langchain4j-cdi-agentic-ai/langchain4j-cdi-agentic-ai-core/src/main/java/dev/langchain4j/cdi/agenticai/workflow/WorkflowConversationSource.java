package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.llm.ConversationSource;
import dev.langchain4j.memory.ChatMemory;
import java.util.Optional;
import java.util.function.Supplier;

/** Gives the {@code LargeLanguageModel} facade the conversation of the workflow running on the current thread. */
public final class WorkflowConversationSource implements ConversationSource {

    @Override
    public Optional<Object> runId() {
        return WorkflowContext.currentRun().map(WorkflowRun::id);
    }

    @Override
    public Optional<ChatMemory> chatMemory(Supplier<ChatMemory> factory) {
        return WorkflowContext.currentRun().map(run -> run.chatMemory(factory));
    }

    @Override
    public Optional<Class<?>> agentClass() {
        return WorkflowContext.currentRun().map(run -> run.agent().agentClass());
    }
}
