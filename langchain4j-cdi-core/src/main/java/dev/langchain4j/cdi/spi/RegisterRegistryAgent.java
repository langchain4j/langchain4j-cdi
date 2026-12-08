package dev.langchain4j.cdi.spi;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Stereotype;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Stereotype to register an interface as a LangChain4j REGISTRY agent: an agent taken already built from the
 * {@link dev.langchain4j.agentic.planner.AgentsRegistry}, which discovers its providers through
 * {@link java.util.ServiceLoader}.
 *
 * <p>The bean can be listed in the {@code subAgentNames} of the other agents. Its name, description, output key and the
 * other settings are the ones of the agent in the registry.
 */
@Retention(RUNTIME)
@Target(ElementType.TYPE)
@Stereotype
public @interface RegisterRegistryAgent {

    /**
     * CDI scope for the agent bean.
     *
     * @return the scope annotation class
     */
    Class<? extends Annotation> scope() default ApplicationScoped.class;

    /**
     * CDI bean name of the agent, used to list it in {@code subAgentNames}. Supports expressions.
     *
     * @return the agent bean name
     */
    String name() default "";

    /**
     * Name of the agent in the {@link dev.langchain4j.agentic.planner.AgentsRegistry}. Supports expressions.
     *
     * @return the name of the agent in the registry
     */
    String registryName();
}
