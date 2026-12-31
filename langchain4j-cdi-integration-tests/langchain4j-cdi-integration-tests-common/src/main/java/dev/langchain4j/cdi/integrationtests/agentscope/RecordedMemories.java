package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Chat memory provider that lets a test see what its chat memories hold. */
@ApplicationScoped
@Named("recordedMemories")
public class RecordedMemories implements ChatMemoryProvider {

    private final Map<Object, ChatMemory> memories = new ConcurrentHashMap<>();

    /** Creates a new instance. */
    public RecordedMemories() {}

    @Override
    public ChatMemory get(Object memoryId) {
        return memories.computeIfAbsent(memoryId, id -> MessageWindowChatMemory.withMaxMessages(10));
    }

    /** @return the number of messages held by all the chat memories */
    public int messages() {
        return memories.values().stream()
                .mapToInt(memory -> memory.messages().size())
                .sum();
    }
}
