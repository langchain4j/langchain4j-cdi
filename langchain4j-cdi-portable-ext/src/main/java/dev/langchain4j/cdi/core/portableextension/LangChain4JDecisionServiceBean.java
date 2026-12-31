package dev.langchain4j.cdi.core.portableextension;

import dev.langchain4j.cdi.decision.CommonDecisionServiceCreator;
import dev.langchain4j.cdi.spi.RegisterDecisionService;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import java.lang.annotation.Annotation;
import java.util.Collections;
import java.util.Set;

/**
 * CDI {@link Bean} implementation that creates AI decision service proxies for interfaces annotated with
 * {@link RegisterDecisionService}.
 *
 * @param <T> the AI decision service interface type
 * @author Buhake Sindi
 * @since 08 October 2026
 */
public class LangChain4JDecisionServiceBean<T> extends LangChain4JBean<T> {

    private final Class<T> serviceInterfaceClass;

    /**
     * Creates a new bean definition for the given AI decision service interface.
     *
     * @param serviceInterfaceClass the interface annotated with {@link RegisterDecisionService}
     * @param beanManager the CDI bean manager used for interception support
     */
    public LangChain4JDecisionServiceBean(Class<T> serviceInterfaceClass, BeanManager beanManager) {
        super(
                serviceInterfaceClass,
                serviceInterfaceClass
                        .getAnnotation(RegisterDecisionService.class)
                        .scope(),
                beanManager);
        this.serviceInterfaceClass = serviceInterfaceClass;
    }

    @Override
    T createRaw() {
        return CommonDecisionServiceCreator.create(CDI.current(), serviceInterfaceClass);
    }

    @Override
    public String getName() {
        return "registeredDecisionService-" + serviceInterfaceClass.getName();
    }

    @Override
    public Set<Class<? extends Annotation>> getStereotypes() {
        return Collections.singleton(RegisterDecisionService.class);
    }

    @Override
    public String toString() {
        return "DecisionService [ interfaceType: " + serviceInterfaceClass.getSimpleName() + " ] with Qualifiers ["
                + getQualifiers() + "]";
    }
}
