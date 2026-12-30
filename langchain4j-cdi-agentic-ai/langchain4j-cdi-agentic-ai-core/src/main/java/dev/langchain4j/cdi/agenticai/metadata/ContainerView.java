package dev.langchain4j.cdi.agenticai.metadata;

import java.lang.annotation.Annotation;

/**
 * What only the CDI container knows about an agent, and that {@link AgentMetadataReader} cannot read from the class:
 * extensions can change the scope of a bean.
 */
@FunctionalInterface
public interface ContainerView {

    /** @return the scope of the bean of the agent, as the container resolved it */
    Class<? extends Annotation> scope();
}
