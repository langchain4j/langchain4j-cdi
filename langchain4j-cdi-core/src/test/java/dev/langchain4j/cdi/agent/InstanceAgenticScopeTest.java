package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verifyNoInteractions;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.AgenticScopeOwner;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.agentic.scope.AgenticScopeAccess;
import dev.langchain4j.agentic.scope.AgenticScopeKey;
import dev.langchain4j.agentic.scope.AgenticScopePersister;
import dev.langchain4j.agentic.scope.AgenticScopeStore;
import dev.langchain4j.agentic.scope.DefaultAgenticScope;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.memory.ChatMemoryAccess;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ConversationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.SessionScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests that the agentic scope of a composed agent is bound to the bean instance when its CDI scope asks for it. */
class InstanceAgenticScopeTest {

    /** Counts its runs in the agentic scope. */
    public static class Visits {

        @Agent(name = "visits", description = "Counts the visits", outputKey = "visits")
        public int visit(AgenticScope scope) {
            return scope.readState("visits", 0) + 1;
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(scope = RequestScoped.class, subAgentNames = "visits", outputKey = "visits")
    interface RequestVisits {
        int visit();
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(subAgentNames = "visits", outputKey = "visits")
    interface SharedVisits {
        int visit();
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(scope = RequestScoped.class, subAgentNames = "visits", outputKey = "visits")
    interface UserVisits {
        int visit(@MemoryId String user);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = "visits",
            outputKey = "visits",
            defaultMemoryIdSupplierName = "currentUser")
    interface NamedVisits {
        int visit();
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(scope = RequestScoped.class)
    interface RequestWriter {
        @Agent
        String write();
    }

    /** An AI agent with a chat memory for the memory id of the agentic scope. */
    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(chatModelName = "model", chatMemoryProviderName = "memories", outputKey = "text")
    public interface Writer {
        @Agent(name = "writer", description = "Writes")
        @UserMessage("write")
        String write(@MemoryId Object memoryId);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(subAgentNames = "writer", outputKey = "text")
    public interface Inner {
        String write();
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(scope = RequestScoped.class, subAgentNames = "inner", outputKey = "text")
    interface Outer {
        String write();
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(subAgentNames = "writer", outputKey = "text")
    interface UserWriter {
        String write(@MemoryId String user);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(chatModelName = "model", chatMemoryProviderName = "memories", outputKey = "text")
    public interface Editor {
        @Agent(name = "editor", description = "Edits")
        @UserMessage("edit")
        String edit(@MemoryId Object memoryId);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"writer", "editor"},
            outputKey = "text")
    interface TwoWriters {
        String write(@MemoryId String user);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSupervisorAgent(
            scope = RequestScoped.class,
            chatModelName = "planner",
            chatMemoryProviderName = "memories",
            subAgentNames = "visits")
    interface RequestSupervisor {
        String ask(@V("request") String request);
    }

    private final Instance<Object> lookup = lookup();

    InstanceAgenticScopeTest() {
        bind(lookup, "visits", new Visits());
    }

    @Test
    void onlyScopesWithAnInstancePerContextAreBound() {
        assertTrue(InstanceAgenticScope.isBoundTo(RequestScoped.class));
        assertTrue(InstanceAgenticScope.isBoundTo(SessionScoped.class));
        assertTrue(InstanceAgenticScope.isBoundTo(ConversationScoped.class));
        assertFalse(InstanceAgenticScope.isBoundTo(ApplicationScoped.class));
        assertFalse(InstanceAgenticScope.isBoundTo(Singleton.class));
        assertFalse(InstanceAgenticScope.isBoundTo(Dependent.class));
    }

    @Test
    void eachInstanceKeepsItsOwnState() {
        RequestVisits first = CommonAgentCreator.create(lookup, RequestVisits.class);
        RequestVisits second = CommonAgentCreator.create(lookup, RequestVisits.class);

        assertEquals(1, first.visit());
        assertEquals(2, first.visit());
        assertEquals(1, second.visit());
    }

    @Test
    void destroyDeletesTheAgenticScopeOfTheInstance() {
        RequestVisits agent = CommonAgentCreator.create(lookup, RequestVisits.class);
        agent.visit();
        assertEquals(1, scopesInMemory(agent));

        CommonAgentCreator.destroy(RequestVisits.class, agent);

        assertEquals(0, scopesInMemory(agent));
    }

    @Test
    void applicationScopedAgentStartsAfreshOnEachInvocation() {
        SharedVisits agent = CommonAgentCreator.create(lookup, SharedVisits.class);

        assertEquals(1, agent.visit());
        assertEquals(1, agent.visit());
    }

    @Test
    void memoryIdParameterTakesPrecedenceAndSurvivesTheInstance() {
        UserVisits agent = CommonAgentCreator.create(lookup, UserVisits.class);

        assertEquals(1, agent.visit("ann"));
        assertEquals(1, agent.visit("bob"));
        assertEquals(2, agent.visit("ann"));
        CommonAgentCreator.destroy(UserVisits.class, agent);

        assertNotNull(((AgenticScopeAccess) agent).getAgenticScope("ann"));
    }

    @Test
    void namedSupplierTakesPrecedenceAndSurvivesTheInstance() {
        bind(lookup, "currentUser", (Supplier<Object>) () -> "ann");
        NamedVisits agent = CommonAgentCreator.create(lookup, NamedVisits.class);

        assertEquals(1, agent.visit());
        CommonAgentCreator.destroy(NamedVisits.class, agent);

        assertNotNull(((AgenticScopeAccess) agent).getAgenticScope("ann"));
    }

    @Test
    void applicationIdsWithTheGeneratedPrefixAreNotOwned() {
        String id = InstanceAgenticScope.MEMORY_ID_PREFIX + "application";
        UserVisits parameter = CommonAgentCreator.create(lookup, UserVisits.class);
        bind(lookup, "currentUser", (Supplier<Object>) () -> id);
        NamedVisits supplier = CommonAgentCreator.create(lookup, NamedVisits.class);

        parameter.visit(id);
        supplier.visit();
        CommonAgentCreator.destroy(UserVisits.class, parameter);
        CommonAgentCreator.destroy(NamedVisits.class, supplier);

        assertNotNull(((AgenticScopeAccess) parameter).getAgenticScope(id));
        assertNotNull(((AgenticScopeAccess) supplier).getAgenticScope(id));
    }

    @Test
    void unresolvableNamedSupplierIsNotReplaced() {
        NamedVisits agent = CommonAgentCreator.create(lookup, NamedVisits.class);

        assertEquals(1, agent.visit());
        assertEquals(1, agent.visit());
    }

    @Test
    void destroyAcceptsAnInstanceThatIsNotAnAgentOrNeverRan() {
        assertDoesNotThrow(() -> CommonAgentCreator.destroy(RequestVisits.class, new Object()));
        RequestVisits unused = CommonAgentCreator.create(lookup, RequestVisits.class);
        assertDoesNotThrow(() -> CommonAgentCreator.destroy(RequestVisits.class, unused));
        assertNull(((AgenticScopeAccess) unused).getAgenticScope("ann"));
    }

    @Test
    void destroyLeavesAnAgentThatIsNotComposedAlone() {
        AgenticScopeOwner agent = mock(AgenticScopeOwner.class);

        CommonAgentCreator.destroy(RequestWriter.class, agent);

        verifyNoInteractions(agent);
    }

    @Test
    void destroyDeletesTheChatMemoryOfANestedSubAgent() {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("written"));
        Writer writer = CommonAgentCreator.create(lookup, Writer.class);
        bind(lookup, "writer", writer);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);

        agent.write();
        agent.write();
        ChatMemory memory = onlyBoundMemory(memories);
        assertEquals(4, memory.messages().size());
        CommonAgentCreator.destroy(Outer.class, agent);

        assertEquals(List.of(), memory.messages());
        // the shared sub-agent does not keep the empty chat memory of each instance that ran it either
        Object memoryId = memories.keySet().iterator().next();
        assertNull(((ChatMemoryAccess) writer).getChatMemory(memoryId));
    }

    @Test
    void destroyDeletesTheChatMemoryOfASubAgentDestroyedBefore() {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("written"));
        Writer writer = CommonAgentCreator.create(lookup, Writer.class);
        bind(lookup, "writer", writer);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);
        agent.write();
        ChatMemory memory = onlyBoundMemory(memories);
        assertEquals(2, memory.messages().size());

        // behind the client proxy of a destroyed sub-agent is a new instance, which knows no chat memory
        ((ChatMemoryAccess) writer).evictChatMemory(memories.keySet().iterator().next());
        CommonAgentCreator.destroy(Outer.class, agent);

        assertEquals(List.of(), memory.messages());
    }

    @Test
    void destroyCleansTheMemoryEvenAfterTheScopeWasEvicted() {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("written"));
        Writer writer = CommonAgentCreator.create(lookup, Writer.class);
        bind(lookup, "writer", writer);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);
        agent.write();
        Object id = memories.keySet().iterator().next();
        ChatMemory memory = memories.get(id);

        ((AgenticScopeAccess) agent).evictAgenticScope(id);
        assertEquals(2, memory.messages().size(), "eviction must retain stored messages");
        CommonAgentCreator.destroy(Outer.class, agent);

        assertTrue(memory.messages().isEmpty());
        assertNull(((ChatMemoryAccess) writer).getChatMemory(id));
    }

    @Test
    void deletingTheScopeStartsAFreshConversation() {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("first", "second"));
        Writer writer = CommonAgentCreator.create(lookup, Writer.class);
        bind(lookup, "writer", writer);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);
        agent.write();
        Object id = memories.keySet().iterator().next();

        assertTrue(((AgenticScopeAccess) agent).deleteAgenticScope(id));

        assertEquals(List.of(), memories.get(id).messages());
        assertNull(((ChatMemoryAccess) writer).getChatMemory(id));
        agent.write();
        assertEquals(2, memories.get(id).messages().size());
        CommonAgentCreator.destroy(Outer.class, agent);
        assertEquals(List.of(), memories.get(id).messages());
    }

    @Test
    void deletingAScopeOfTheApplicationDeletesOnlyItsMessages() {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("for ann", "for bob"));
        bind(lookup, "writer", CommonAgentCreator.create(lookup, Writer.class));
        UserWriter agent = CommonAgentCreator.create(lookup, UserWriter.class);
        agent.write("ann");
        agent.write("bob");

        assertTrue(((AgenticScopeAccess) agent).deleteAgenticScope("ann"));

        assertEquals(List.of(), memories.get("ann").messages());
        assertEquals(2, memories.get("bob").messages().size());
    }

    @Test
    void aFailingChatMemoryDoesNotKeepTheOthersFromBeingDeleted() {
        ChatMemory failing = spy(MessageWindowChatMemory.withMaxMessages(10));
        doThrow(new IllegalStateException("store is down")).when(failing).clear();
        ChatMemory working = MessageWindowChatMemory.withMaxMessages(10);
        bind(lookup, "model", ChatModel.class, answering("a", "b"));
        bind(lookup, "memories", ChatMemoryProvider.class, id -> failing);
        bind(lookup, "writer", CommonAgentCreator.create(lookup, Writer.class));
        bind(lookup, "memories", ChatMemoryProvider.class, id -> working);
        bind(lookup, "editor", CommonAgentCreator.create(lookup, Editor.class));
        TwoWriters agent = CommonAgentCreator.create(lookup, TwoWriters.class);
        agent.write("ann");
        assertEquals(2, working.messages().size());
        AgenticScopeAccess access = (AgenticScopeAccess) agent;

        assertEquals(
                "store is down",
                assertThrows(IllegalStateException.class, () -> access.deleteAgenticScope("ann"))
                        .getMessage());

        assertEquals(List.of(), working.messages());
        assertNull(access.getAgenticScope("ann"));
    }

    @Test
    void destroyCleansTrackedMemoryAfterTheScopeWasDeleted() {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("written"));
        Writer writer = CommonAgentCreator.create(lookup, Writer.class);
        bind(lookup, "writer", writer);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);
        agent.write();
        Object id = memories.keySet().iterator().next();
        ChatMemory memory = memories.get(id);

        ((AgenticScopeAccess) agent).deleteAgenticScope(id);
        CommonAgentCreator.destroy(Outer.class, agent);

        assertTrue(memory.messages().isEmpty());
        assertNull(((ChatMemoryAccess) writer).getChatMemory(id));
    }

    @Test
    void aChatMemoryIsClearedOnceByADeletion() {
        StrictStore store = bindStrictMemories();
        bind(lookup, "model", ChatModel.class, answering("first", "second"));
        bind(lookup, "writer", CommonAgentCreator.create(lookup, Writer.class));
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);
        agent.write();
        Object id = store.messages.keySet().iterator().next();

        assertTrue(((AgenticScopeAccess) agent).deleteAgenticScope(id));
        assertEquals(List.of(id), store.deletions);

        // nothing was written since: the destruction has nothing to delete
        assertDoesNotThrow(() -> CommonAgentCreator.destroy(Outer.class, agent));
        assertEquals(List.of(id), store.deletions);
    }

    @Test
    void theChatMemoryOfASupervisorIsClearedOnceByItsDestruction() {
        StrictStore store = bindStrictMemories();
        String done = "{\"agentName\": \"done\", \"arguments\": {\"response\": \"ok\"}}";
        bind(lookup, "planner", ChatModel.class, answering(done));
        RequestSupervisor agent = CommonAgentCreator.create(lookup, RequestSupervisor.class);
        agent.ask("nothing");
        Object id = store.messages.keySet().iterator().next();

        assertDoesNotThrow(() -> CommonAgentCreator.destroy(RequestSupervisor.class, agent));

        assertEquals(List.of(id), store.deletions);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aCallAfterTheDestructionTracksNothing(boolean calledBefore) {
        Map<Object, ChatMemory> memories = bindMemories();
        bind(lookup, "model", ChatModel.class, answering("first", "late"));
        bind(lookup, "writer", CommonAgentCreator.create(lookup, Writer.class));
        bind(lookup, "inner", CommonAgentCreator.create(lookup, Inner.class));
        Outer agent = CommonAgentCreator.create(lookup, Outer.class);
        if (calledBefore) {
            agent.write();
        }
        CommonAgentCreator.destroy(Outer.class, agent);

        agent.write();

        Object id = memories.keySet().iterator().next();
        assertTrue(id.toString().startsWith(InstanceAgenticScope.MEMORY_ID_PREFIX));
        assertFalse(InstanceAgenticScope.ACTIVE_IDS.containsKey(id));
    }

    @Test
    void supervisorKeepsItsStateAndChatMemoryUntilItIsDestroyed() {
        Map<Object, ChatMemory> memories = bindMemories();
        String visit = "{\"agentName\": \"visits\", \"arguments\": {}}";
        String done = "{\"agentName\": \"done\", \"arguments\": {\"response\": \"ok\"}}";
        bind(lookup, "planner", ChatModel.class, answering(visit, done, visit, done));
        RequestSupervisor agent = CommonAgentCreator.create(lookup, RequestSupervisor.class);

        agent.ask("visit");
        ChatMemory memory = onlyBoundMemory(memories);
        int messagesOfOneCall = memory.messages().size();
        agent.ask("visit again");

        assertEquals(1, scopesInMemory(agent));
        AgenticScope scope = ((AgenticScopeAccess) agent)
                .getAgenticScope(memories.keySet().iterator().next());
        assertEquals(2, scope.readState("visits", 0));
        assertSame(memory, onlyBoundMemory(memories));
        assertTrue(memory.messages().size() > messagesOfOneCall);
        CommonAgentCreator.destroy(RequestSupervisor.class, agent);

        assertEquals(0, scopesInMemory(agent));
        assertEquals(List.of(), memory.messages());
    }

    @Test
    void destroyDeletesTheAgenticScopeOfTheInstanceFromTheStoreToo() {
        RecordingStore store = new RecordingStore();
        AgenticScopePersister.setStore(store);
        try {
            RequestVisits bound = CommonAgentCreator.create(lookup, RequestVisits.class);
            UserVisits named = CommonAgentCreator.create(lookup, UserVisits.class);
            bound.visit();
            named.visit("ann");
            assertEquals(2, store.getAllKeys().size());

            CommonAgentCreator.destroy(RequestVisits.class, bound);
            CommonAgentCreator.destroy(UserVisits.class, named);

            assertEquals(Set.of(new AgenticScopeKey(UserVisits.class.getName(), "ann")), store.getAllKeys());
        } finally {
            AgenticScopePersister.setStore(null);
        }
    }

    /** Rejects the deletion of messages it does not have. */
    private static final class StrictStore implements ChatMemoryStore {
        final Map<Object, List<ChatMessage>> messages = new ConcurrentHashMap<>();
        final List<Object> deletions = new ArrayList<>();

        @Override
        public List<ChatMessage> getMessages(Object memoryId) {
            return messages.getOrDefault(memoryId, List.of());
        }

        @Override
        public void updateMessages(Object memoryId, List<ChatMessage> updated) {
            messages.put(memoryId, List.copyOf(updated));
        }

        @Override
        public void deleteMessages(Object memoryId) {
            deletions.add(memoryId);
            if (messages.remove(memoryId) == null) {
                throw new IllegalStateException("no messages for " + memoryId);
            }
        }
    }

    private StrictStore bindStrictMemories() {
        StrictStore store = new StrictStore();
        bind(
                lookup,
                "memories",
                ChatMemoryProvider.class,
                id -> MessageWindowChatMemory.builder()
                        .id(id)
                        .maxMessages(10)
                        .chatMemoryStore(store)
                        .build());
        return store;
    }

    private Map<Object, ChatMemory> bindMemories() {
        Map<Object, ChatMemory> memories = new ConcurrentHashMap<>();
        bind(
                lookup,
                "memories",
                ChatMemoryProvider.class,
                id -> memories.computeIfAbsent(id, key -> MessageWindowChatMemory.withMaxMessages(100)));
        return memories;
    }

    private static ChatMemory onlyBoundMemory(Map<Object, ChatMemory> memories) {
        assertEquals(1, memories.size());
        Object id = memories.keySet().iterator().next();
        assertTrue(id.toString().startsWith(InstanceAgenticScope.MEMORY_ID_PREFIX), id.toString());
        return memories.get(id);
    }

    /** @return a model giving the answers in turn, and the last one from then on */
    private static ChatModel answering(String... answers) {
        AtomicInteger calls = new AtomicInteger();
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                String answer = answers[Math.min(calls.getAndIncrement(), answers.length - 1)];
                return ChatResponse.builder().aiMessage(AiMessage.from(answer)).build();
            }
        };
    }

    private static class RecordingStore implements AgenticScopeStore {
        private final Map<AgenticScopeKey, DefaultAgenticScope> scopes = new ConcurrentHashMap<>();

        @Override
        public boolean save(AgenticScopeKey key, DefaultAgenticScope scope) {
            scopes.put(key, scope);
            return true;
        }

        @Override
        public Optional<DefaultAgenticScope> load(AgenticScopeKey key) {
            return Optional.ofNullable(scopes.get(key));
        }

        @Override
        public boolean delete(AgenticScopeKey key) {
            return scopes.remove(key) != null;
        }

        @Override
        public Set<AgenticScopeKey> getAllKeys() {
            return scopes.keySet();
        }
    }

    private static int scopesInMemory(Object agent) {
        return ((AgenticScopeOwner) agent)
                .registry()
                .getAllAgenticScopeKeysInMemory()
                .size();
    }
}
