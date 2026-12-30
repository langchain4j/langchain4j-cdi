package dev.langchain4j.cdi.agent.spi;

import jakarta.enterprise.inject.Instance;
import java.util.Optional;

/**
 * SPI for running, as a sub-agent of a LangChain4j topology, a CDI bean that LangChain4j does not know how to execute:
 * one that is neither a registered agent nor a bean with an {@code @Agent} method.
 *
 * <p>Meant for the {@code langchain4j-cdi-agentic-ai-core} module, which handles the classes annotated with
 * {@code jakarta.ai.agent.Agent}. Implementations are loaded with {@link java.util.ServiceLoader}.
 */
public interface SubAgentExecutorProvider {

    /**
     * A bean that a topology wants to run as a sub-agent.
     *
     * <p>The bean is often a client proxy: an implementation that looks for an annotation which is not
     * {@code @Inherited} has to look at the superclasses of the bean's class too.
     *
     * @param bean the bean, possibly a client proxy
     * @param beanName the name the bean was resolved with in the {@code subAgentNames} of the topology, or {@code null}
     *     when it is not known
     * @param lookup the CDI lookup of the application; {@code null} when the bean is converted outside a CDI container
     */
    record Candidate(Object bean, String beanName, Instance<Object> lookup) {}

    /**
     * Turns a bean named in the {@code subAgentNames} of a topology into something LangChain4j can run as a sub-agent.
     *
     * @param candidate the bean and what is known of it
     * @return an object the {@code subAgents(...)} method of the LangChain4j agent builders accepts (for instance what
     *     {@code AgenticServices.nonAiAgentBuilder(...).build()} returns), or empty when this provider does not handle
     *     the bean
     * @throws RuntimeException when the bean is one of this provider's and cannot be made a sub-agent: the topology is
     *     then not created
     */
    Optional<Object> subAgentFor(Candidate candidate);
}
