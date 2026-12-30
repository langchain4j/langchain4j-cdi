package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.memory.ChatMemory;
import jakarta.enterprise.context.spi.Contextual;
import jakarta.enterprise.context.spi.CreationalContext;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** A run and the workflow-scoped instances that live in it. Used by the thread of the run only. */
final class DefaultWorkflowRun implements WorkflowRun {

    private static final Logger LOGGER = Logger.getLogger(DefaultWorkflowRun.class.getName());

    /** Far more than a run has beans: reached only when beans bring each other back to life on destruction. */
    private static final int MAX_DESTRUCTIONS = 10_000;

    private final Object id = UUID.randomUUID();
    private final AgentMetadata agent;
    private final DefaultWorkflowState state;
    private final Map<Contextual<?>, ContextualInstance<?>> instances = new LinkedHashMap<>();
    private ChatMemory chatMemory;

    DefaultWorkflowRun(AgentMetadata agent, Object event) {
        this.agent = Objects.requireNonNull(agent, "agent");
        this.state = new DefaultWorkflowState(event, agent.trigger().eventType());
    }

    @Override
    public Object id() {
        return id;
    }

    @Override
    public AgentMetadata agent() {
        return agent;
    }

    @Override
    public DefaultWorkflowState state() {
        return state;
    }

    @Override
    public ChatMemory chatMemory(Supplier<ChatMemory> factory) {
        if (chatMemory == null) {
            chatMemory = Objects.requireNonNull(factory.get(), "The chat memory factory returned null");
        }
        return chatMemory;
    }

    // ---- workflow-scoped instances ----

    <T> T instance(Contextual<T> contextual) {
        @SuppressWarnings("unchecked")
        ContextualInstance<T> existing = (ContextualInstance<T>) instances.get(contextual);
        return existing == null ? null : existing.instance;
    }

    <T> T instance(Contextual<T> contextual, CreationalContext<T> creationalContext) {
        T existing = instance(contextual);
        if (existing != null) {
            return existing;
        }
        // Not computeIfAbsent: creating a bean may create others in this same run
        T created = contextual.create(creationalContext);
        T createdMeanwhile = instance(contextual);
        if (createdMeanwhile != null) {
            // The bean asked for itself while it was created: the instance already handed out is the one that stays
            contextual.destroy(created, creationalContext);
            return createdMeanwhile;
        }
        instances.put(contextual, new ContextualInstance<>(contextual, created, creationalContext));
        return created;
    }

    void destroy(Contextual<?> contextual) {
        ContextualInstance<?> removed = instances.remove(contextual);
        if (removed != null) {
            removed.destroy();
        }
    }

    /**
     * Destroys the instances, in the order they were created: the agent, which the engine creates first, can still use
     * the other workflow-scoped beans in its {@code @PreDestroy} method. An instance that such a method brings back to
     * life is destroyed as well, and one that fails to be destroyed does not keep the others alive.
     *
     * @throws Error the first error thrown by the destruction of an instance, once all of them are destroyed
     */
    void destroyInstances() {
        Error firstError = null;
        int destroyed = 0;
        while (!instances.isEmpty()) {
            Iterator<ContextualInstance<?>> oldest = instances.values().iterator();
            ContextualInstance<?> instance = oldest.next();
            oldest.remove();
            if (++destroyed > MAX_DESTRUCTIONS) {
                LOGGER.log(
                        Level.WARNING,
                        "The workflow-scoped beans of agent {0} keep creating each other while they are destroyed:"
                                + " the remaining ones are dropped without being destroyed",
                        agent.name());
                instances.clear();
                break;
            }
            try {
                instance.destroy();
            } catch (RuntimeException e) {
                LOGGER.log(
                        Level.WARNING,
                        "A workflow-scoped bean of agent " + agent.name() + " failed to be destroyed",
                        e);
            } catch (Error e) {
                if (firstError == null) {
                    firstError = e;
                } else {
                    firstError.addSuppressed(e);
                }
            }
        }
        chatMemory = null;
        if (firstError != null) {
            throw firstError;
        }
    }

    private record ContextualInstance<T>(Contextual<T> contextual, T instance, CreationalContext<T> creationalContext) {
        void destroy() {
            contextual.destroy(instance, creationalContext);
        }
    }
}
