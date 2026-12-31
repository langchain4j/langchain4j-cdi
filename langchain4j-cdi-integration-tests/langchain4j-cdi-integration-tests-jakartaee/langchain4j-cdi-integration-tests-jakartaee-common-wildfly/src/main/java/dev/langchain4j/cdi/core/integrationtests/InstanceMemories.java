package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

/** Chat memory provider that keeps nothing: only the AI service that asked for a chat memory holds it. */
@ApplicationScoped
@Named("instanceMemories")
public class InstanceMemories implements ChatMemoryProvider {

    /** Creates a new instance. */
    public InstanceMemories() {}

    @Override
    public ChatMemory get(Object memoryId) {
        return MessageWindowChatMemory.withMaxMessages(10);
    }
}
