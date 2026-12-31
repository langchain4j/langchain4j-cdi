package dev.langchain4j.cdi.agent;

import dev.langchain4j.agentic.internal.AgentExecutor;
import dev.langchain4j.agentic.internal.AgentUtil;
import dev.langchain4j.agentic.internal.AgenticScopeOwner;
import dev.langchain4j.agentic.internal.InternalAgent;
import dev.langchain4j.agentic.observability.MonitoredAgent;
import dev.langchain4j.agentic.planner.AgentInstance;
import dev.langchain4j.agentic.scope.AgenticScopeAccess;
import dev.langchain4j.agentic.scope.ResultWithAgenticScope;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.memory.ChatMemoryAccess;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Singleton;
import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Binds the agentic scope of a composed agent to the CDI scope of its bean: each bean instance has a memory id of its
 * own, under which LangChain4j keeps the agentic scope of its invocations, and the agentic scope is deleted with the
 * instance.
 *
 * <p>Ownership is recorded independently of the ID's spelling and of the registry's currently cached scopes.
 */
final class InstanceAgenticScope {

    static final String MEMORY_ID_PREFIX = "cdi-agent-instance-";

    private static final Logger LOGGER = Logger.getLogger(InstanceAgenticScope.class.getName());

    private static final Map<Object, OwnedMemoryId> OWNERS = Collections.synchronizedMap(new WeakHashMap<>());

    /** The generated memory ids in use, from the first call of their agent until {@link #delete}. */
    static final Map<Object, OwnedMemoryId> ACTIVE_IDS = new ConcurrentHashMap<>();

    /** The types whose methods LangChain4j answers without running the agent. */
    private static final Set<Class<?>> FRAMEWORK_TYPES = Set.of(
            Object.class,
            AgentInstance.class,
            InternalAgent.class,
            AgenticScopeOwner.class,
            AgenticScopeAccess.class,
            ChatMemoryAccess.class,
            MonitoredAgent.class);

    private InstanceAgenticScope() {}

    /**
     * An application-scoped or singleton agent is shared by all its callers, which must not see each other's state. A
     * dependent one may never be destroyed when it is obtained programmatically, and would leak its agentic scope.
     */
    static boolean isBoundTo(Class<? extends Annotation> scope) {
        return scope != ApplicationScoped.class && scope != Singleton.class && scope != Dependent.class;
    }

    /** @return a supplier that always gives the same new memory id */
    static OwnedMemoryId newMemoryIdSupplier() {
        return new OwnedMemoryId();
    }

    static final class OwnedMemoryId implements Supplier<Object> {
        private final String id = MEMORY_ID_PREFIX + UUID.randomUUID();

        /**
         * The chat memories created for this id, by the agent they belong to. The sub-agent may be destroyed before the
         * agent that runs it, even when both have the same scope, and its memories are then out of its reach. A
         * sub-agent created again replaces its own.
         */
        private final Map<Class<?>, ChatMemory> chatMemories = new ConcurrentHashMap<>();

        /** Fair: the calls of a conversation are answered in their order. */
        private final ReentrantLock calls = new ReentrantLock(true);

        private boolean used;
        private boolean released;

        /** A call made after the destruction of the agent still gets the id, which nothing would remove again. */
        @Override
        public synchronized Object get() {
            if (!released) {
                ACTIVE_IDS.put(id, this);
                used = true;
            }
            return id;
        }

        /**
         * Runs the agent when no other thread does. LangChain4j keeps the position of a workflow in its agentic scope:
         * a call made during another would go on from there, skip the first agents and return the result of the other.
         */
        private Object callAlone(InvocationHandler handler, Object proxy, Method method, Object[] args)
                throws Throwable {
            try {
                calls.lockInterruptibly();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for another call on the same agent", e);
            }
            try {
                Object result = handler.invoke(proxy, method, args);
                if (result instanceof ResultWithAgenticScope<?> suspended && suspended.suspended()) {
                    return resumedAlone(suspended, () -> callAlone(handler, proxy, method, args));
                }
                return result;
            } finally {
                calls.unlock();
            }
        }

        /** The result LangChain4j gives resumes the agent with the same call, but without this lock. */
        @SuppressWarnings("unchecked")
        private static <T> ResultWithAgenticScope<T> resumedAlone(
                ResultWithAgenticScope<T> suspended, Resumption resumption) {
            return new ResultWithAgenticScope<>(suspended.agenticScope(), suspended.result(), true, () -> {
                try {
                    return (ResultWithAgenticScope<T>) resumption.resume();
                } catch (RuntimeException | Error e) {
                    throw e;
                } catch (Throwable e) {
                    throw new UndeclaredThrowableException(e);
                }
            });
        }

        private synchronized boolean isUsed() {
            return used;
        }

        private synchronized void release() {
            released = true;
            ACTIVE_IDS.remove(id, this);
        }
    }

    @FunctionalInterface
    private interface Resumption {
        Object resume() throws Throwable;
    }

    static <T> T attach(T agent, OwnedMemoryId memoryId) {
        if (memoryId != null && agent instanceof AgenticScopeOwner) {
            OWNERS.put(agent, memoryId);
        }
        return agent;
    }

    /**
     * Creates the proxies of a composed agent. LangChain4j asks for the one of the bean first, and then for one each
     * time the agent is run as a sub-agent, on the agentic scope of its caller: only the calls on the former use the
     * memory id of the instance.
     *
     * @param memoryId the memory id of the bean instance, {@code null} if it has none
     */
    static Function<InternalAgent, Object> agentFactory(OwnedMemoryId memoryId) {
        AtomicReference<OwnedMemoryId> ofTheBean = new AtomicReference<>(memoryId);
        return agent -> createProxy(agent, ofTheBean.getAndSet(null));
    }

    /**
     * LangChain4j only deletes the chat memories of the sub-agents it knows as AI agents, and
     * {@link CommonAgentCreator#toAgentExecutor} gives it the agent beans as non-AI ones:
     * {@link AgenticScopeAccess#deleteAgenticScope} deletes theirs here, whatever the memory id.
     *
     * @param agent the invocation handler of the agent
     * @param memoryId the memory id whose agentic scope the calls share, {@code null} if they do not share one
     */
    private static Object createProxy(InternalAgent agent, OwnedMemoryId memoryId) {
        InvocationHandler handler = (InvocationHandler) agent;
        return AgentUtil.buildAgent(agent.type(), (proxy, method, args) -> {
            if (method.getDeclaringClass() == AgenticScopeAccess.class
                    && "deleteAgenticScope".equals(method.getName())) {
                return deleteAgenticScope(agent, proxy, method, args);
            }
            if (memoryId != null && usesDefaultMemoryId(method)) {
                return memoryId.callAlone(handler, proxy, method, args);
            }
            return handler.invoke(proxy, method, args);
        });
    }

    /** @return whether the method runs the agent, without a memory id of the application */
    private static boolean usesDefaultMemoryId(Method method) {
        return !FRAMEWORK_TYPES.contains(method.getDeclaringClass())
                && Arrays.stream(method.getParameters())
                        .noneMatch(parameter -> parameter.isAnnotationPresent(MemoryId.class));
    }

    /** As LangChain4j does, goes on when a chat memory cannot be deleted, and throws the first failure at the end. */
    private static Object deleteAgenticScope(InternalAgent agent, Object proxy, Method method, Object[] args)
            throws Throwable {
        Deletion deletion = new Deletion();
        Object deleted = null;
        try {
            deleted = ((InvocationHandler) agent).invoke(proxy, method, args);
        } catch (RuntimeException e) {
            deletion.add(e);
        }
        deleteChatMemories(agent, args[0], deletion);
        clearBoundChatMemories(args[0], deletion);
        deletion.throwFirst();
        return deleted;
    }

    /**
     * The deletion of an agentic scope and of its chat memories. It goes on after a failure: the first one is thrown at
     * the end, with the next ones as suppressed exceptions.
     */
    private static final class Deletion {
        private final Set<ChatMemory> handled = Collections.newSetFromMap(new IdentityHashMap<>());
        private RuntimeException first;

        /**
         * Clears a chat memory once, although it can be found both in its sub-agent and among the tracked ones. One
         * that is already empty, which LangChain4j or an earlier deletion cleared, is skipped: its store may refuse to
         * delete what it no longer has.
         */
        void clear(ChatMemory chatMemory) {
            if (handled.add(chatMemory) && !chatMemory.messages().isEmpty()) {
                chatMemory.clear();
            }
        }

        void add(RuntimeException failure) {
            if (first == null) {
                first = failure;
            } else if (first != failure) {
                first.addSuppressed(failure);
            }
        }

        void throwFirst() {
            if (first != null) {
                throw first;
            }
        }
    }

    /** @return the provider, whose chat memories are deleted with the agentic scope they were created for */
    static ChatMemoryProvider bound(ChatMemoryProvider provider, Class<?> agentInterface) {
        return memoryId -> {
            ChatMemory chatMemory = provider.get(memoryId);
            OwnedMemoryId owned = ACTIVE_IDS.get(memoryId);
            if (chatMemory != null && owned != null) {
                owned.chatMemories.put(agentInterface, chatMemory);
            }
            return chatMemory;
        };
    }

    /**
     * Deletes the agentic scope bound to the given agent, with the chat memories its sub-agents hold for it. Those the
     * application named itself, with {@code @MemoryId} or a default memory id supplier, are left alone.
     */
    static void delete(Object agent) {
        if (!(agent instanceof AgenticScopeOwner) || !(agent instanceof AgenticScopeAccess access)) {
            return;
        }
        OwnedMemoryId owned = OWNERS.remove(agent);
        if (owned == null) {
            return;
        }
        try {
            if (owned.isUsed()) {
                access.deleteAgenticScope(owned.id);
            }
        } finally {
            owned.release();
        }
    }

    /** The chat memories stay tracked until the agent is destroyed: a sub-agent out of reach may still use its own. */
    private static void clearBoundChatMemories(Object memoryId, Deletion deletion) {
        OwnedMemoryId owned = ACTIVE_IDS.get(memoryId);
        if (owned == null) {
            return;
        }
        for (ChatMemory chatMemory : owned.chatMemories.values()) {
            try {
                deletion.clear(chatMemory);
            } catch (RuntimeException e) {
                deletion.add(e);
            }
        }
    }

    private static void deleteChatMemories(AgentInstance agent, Object memoryId, Deletion deletion) {
        for (AgentInstance subAgent : agent.subagents()) {
            try {
                Object target = CommonAgentCreator.contextualInstance(
                        subAgent instanceof AgentExecutor executor ? executor.agent() : subAgent);
                if (target instanceof ChatMemoryAccess access) {
                    deleteChatMemory(access, memoryId, deletion);
                }
                if (target instanceof AgentInstance composed) {
                    deleteChatMemories(composed, memoryId, deletion);
                }
            } catch (ContextNotActiveException e) {
                // the sub-agent has a shorter scope and is gone: clearBoundChatMemories deletes what it left
                LOGGER.log(Level.FINE, "A sub-agent is no longer available", e);
            } catch (RuntimeException e) {
                deletion.add(e);
            }
        }
    }

    /**
     * Does what the private {@code evictChatMemory} of the LangChain4j {@code PlannerBasedInvocationHandler} does for
     * the sub-agents it knows as AI agents: to be kept in line with it.
     */
    private static void deleteChatMemory(ChatMemoryAccess access, Object memoryId, Deletion deletion) {
        ChatMemory chatMemory = access.getChatMemory(memoryId);
        if (chatMemory == null) {
            return;
        }
        deletion.clear(chatMemory);
        try {
            access.evictChatMemory(memoryId);
        } catch (UnsupportedOperationException e) {
            LOGGER.log(Level.FINE, "A single chat memory, not kept by memory id, cannot be evicted", e);
        }
    }
}
