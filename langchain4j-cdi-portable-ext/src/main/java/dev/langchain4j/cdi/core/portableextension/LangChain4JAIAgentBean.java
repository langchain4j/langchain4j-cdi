package dev.langchain4j.cdi.core.portableextension;

import dev.langchain4j.agentic.internal.AgenticScopeOwner;
import dev.langchain4j.agentic.internal.InternalAgent;
import dev.langchain4j.agentic.scope.AgenticScopeAccess;
import dev.langchain4j.cdi.agent.AgentAnnotationMeta;
import dev.langchain4j.cdi.agent.CommonAgentCreator;
import dev.langchain4j.cdi.aiservice.CdiLookupHelper;
import dev.langchain4j.cdi.spi.RegisterHumanInTheLoopAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.service.memory.ChatMemoryAccess;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * CDI {@link Bean} implementation that creates agent proxies for interfaces annotated with one of the agent topology
 * stereotypes (e.g. {@code @RegisterSimpleAgent}, {@code @RegisterSequenceAgent}).
 *
 * @param <T> the agent interface type
 */
public class LangChain4JAIAgentBean<T> extends LangChain4JBean<T> {

    private final Class<T> agentInterfaceClass;
    private final String agentName;
    private final Class<? extends Annotation> stereotypeAnnotationClass;

    /**
     * Creates a new bean definition for the given agent interface.
     *
     * @param agentInterfaceClass the interface annotated with an agent topology stereotype
     * @param beanManager the CDI bean manager used for interception support
     */
    public LangChain4JAIAgentBean(Class<T> agentInterfaceClass, BeanManager beanManager) {
        this(agentInterfaceClass, AgentAnnotationMeta.detect(agentInterfaceClass), beanManager);
    }

    private LangChain4JAIAgentBean(Class<T> agentInterfaceClass, AgentAnnotationMeta meta, BeanManager beanManager) {
        super(agentInterfaceClass, meta != null ? meta.scope() : ApplicationScoped.class, beanManager);
        this.agentInterfaceClass = agentInterfaceClass;
        String resolvedName = meta != null ? CdiLookupHelper.resolveExpression(meta.rawName()) : null;
        this.agentName = (resolvedName != null && !resolvedName.isBlank()) ? resolvedName : null;
        this.stereotypeAnnotationClass = meta != null ? meta.annotationClass() : RegisterSimpleAgent.class;
    }

    @Override
    T createRaw() {
        return CommonAgentCreator.create(CDI.current(), agentInterfaceClass);
    }

    @Override
    void destroyRaw(Object raw) {
        CommonAgentCreator.destroy(agentInterfaceClass, raw);
    }

    @Override
    public Set<Type> getTypes() {
        Set<Type> types = new HashSet<>();
        types.add(agentInterfaceClass);
        types.add(InternalAgent.class);
        types.add(AgenticScopeOwner.class);
        types.add(AgenticScopeAccess.class);
        if (stereotypeAnnotationClass == RegisterHumanInTheLoopAgent.class) {
            types.add(CommonAgentCreator.HumanInTheLoopHolder.class);
        }
        if (CommonAgentCreator.hasChatMemoryAccess(agentInterfaceClass)) {
            types.add(ChatMemoryAccess.class);
        }
        types.add(Object.class);
        return Collections.unmodifiableSet(types);
    }

    @Override
    public Set<Annotation> getQualifiers() {
        Set<Annotation> annotations = new HashSet<>(super.getQualifiers());
        annotations.add(NamedLiteral.of(getName()));
        return Collections.unmodifiableSet(annotations);
    }

    @Override
    public String getName() {
        if (agentName != null) {
            return agentName;
        }
        return CommonAgentCreator.AGENT_BEAN_NAME_PREFIX + agentInterfaceClass.getName();
    }

    @Override
    public Set<Class<? extends Annotation>> getStereotypes() {
        return Collections.singleton(stereotypeAnnotationClass);
    }

    @Override
    public String toString() {
        return "Agent [ interfaceType: " + agentInterfaceClass.getSimpleName() + " ] with Qualifiers ["
                + getQualifiers() + "]";
    }
}
