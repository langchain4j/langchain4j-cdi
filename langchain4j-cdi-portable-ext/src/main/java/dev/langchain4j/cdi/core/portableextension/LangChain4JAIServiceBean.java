package dev.langchain4j.cdi.core.portableextension;

import dev.langchain4j.cdi.aiservice.CommonAIServiceCreator;
import dev.langchain4j.cdi.spi.RegisterAIService;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import java.lang.annotation.Annotation;
import java.util.Collections;
import java.util.Set;

/**
 * CDI {@link Bean} implementation that creates AI service proxies for interfaces annotated with
 * {@link RegisterAIService}.
 *
 * @param <T> the AI service interface type
 * @author Buhake Sindi
 * @since 21 November 2024
 */
public class LangChain4JAIServiceBean<T> extends LangChain4JBean<T> {

    private final Class<T> serviceInterfaceClass;

    /**
     * Creates a new bean definition for the given AI service interface.
     *
     * @param serviceInterfaceClass the interface annotated with {@link RegisterAIService}
     * @param beanManager the CDI bean manager used for interception support
     */
    public LangChain4JAIServiceBean(Class<T> serviceInterfaceClass, BeanManager beanManager) {
        super(
                serviceInterfaceClass,
                serviceInterfaceClass.getAnnotation(RegisterAIService.class).scope(),
                beanManager);
        this.serviceInterfaceClass = serviceInterfaceClass;
    }

    @Override
    T createRaw() {
        return CommonAIServiceCreator.create(CDI.current(), serviceInterfaceClass);
    }

    @Override
    public String getName() {
        return "registeredAIService-" + serviceInterfaceClass.getName();
    }

    @Override
    public Set<Class<? extends Annotation>> getStereotypes() {
        return Collections.singleton(RegisterAIService.class);
    }

    @Override
    public String toString() {
        return "AiService [ interfaceType: " + serviceInterfaceClass.getSimpleName() + " ] with Qualifiers ["
                + getQualifiers() + "]";
    }
}
