package dev.langchain4j.cdi.agenticai.workflow;

import jakarta.enterprise.inject.spi.Annotated;
import jakarta.enterprise.inject.spi.AnnotatedMethod;
import jakarta.enterprise.inject.spi.AnnotatedParameter;
import jakarta.enterprise.inject.spi.AnnotatedType;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.InjectionPoint;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * A parameter of a workflow method, as the injection point it is for the container: what
 * {@code BeanManager.getInjectableReference} is given to find the bean of a parameter.
 *
 * <p>It is described from the method alone, without the {@code AnnotatedType} of the agent, which not every container
 * gives at run time: {@link AnnotatedMethod#getDeclaringType()} of the method of its parameter is {@code null}.
 *
 * @param getMember the workflow method
 * @param position the index of the parameter
 * @param getType the type of the parameter
 * @param getQualifiers the required qualifiers
 * @param getBean the bean of the agent
 */
record ParameterInjectionPoint(
        Method getMember, int position, Type getType, Set<Annotation> getQualifiers, Bean<?> getBean)
        implements InjectionPoint {

    @Override
    public Annotated getAnnotated() {
        return new Parameter(new WorkflowMethod(getMember), position);
    }

    @Override
    public boolean isDelegate() {
        return false;
    }

    @Override
    public boolean isTransient() {
        return false;
    }

    /** What the annotated views of a method and of a parameter have in common: the annotations of an element. */
    private interface Reflective extends Annotated {

        AnnotatedElement element();

        @Override
        default Set<Type> getTypeClosure() {
            return Set.of(getBaseType(), Object.class);
        }

        @Override
        default <T extends Annotation> T getAnnotation(Class<T> annotationType) {
            return element().getAnnotation(annotationType);
        }

        @Override
        default <T extends Annotation> Set<T> getAnnotations(Class<T> annotationType) {
            return Set.of(element().getAnnotationsByType(annotationType));
        }

        @Override
        default Set<Annotation> getAnnotations() {
            return Set.of(element().getAnnotations());
        }

        @Override
        default boolean isAnnotationPresent(Class<? extends Annotation> annotationType) {
            return element().isAnnotationPresent(annotationType);
        }
    }

    private record Parameter(WorkflowMethod getDeclaringCallable, int getPosition)
            implements AnnotatedParameter<Object>, Reflective {

        @Override
        public AnnotatedElement element() {
            return getDeclaringCallable.getJavaMember().getParameters()[getPosition];
        }

        @Override
        public Type getBaseType() {
            return getDeclaringCallable.getJavaMember().getGenericParameterTypes()[getPosition];
        }

        // Narrows the return type that AnnotatedParameter and Reflective both declare
        @Override
        public <T extends Annotation> Set<T> getAnnotations(Class<T> annotationType) {
            return Reflective.super.getAnnotations(annotationType);
        }
    }

    private record WorkflowMethod(Method getJavaMember) implements AnnotatedMethod<Object>, Reflective {

        @Override
        public AnnotatedElement element() {
            return getJavaMember;
        }

        @Override
        public List<AnnotatedParameter<Object>> getParameters() {
            List<AnnotatedParameter<Object>> parameters = new ArrayList<>();
            for (int i = 0; i < getJavaMember.getParameterCount(); i++) {
                parameters.add(new Parameter(this, i));
            }
            return parameters;
        }

        @Override
        public boolean isStatic() {
            return Modifier.isStatic(getJavaMember.getModifiers());
        }

        @Override
        public AnnotatedType<Object> getDeclaringType() {
            return null;
        }

        @Override
        public Type getBaseType() {
            return getJavaMember.getGenericReturnType();
        }

        @Override
        public <T extends Annotation> Set<T> getAnnotations(Class<T> annotationType) {
            return Reflective.super.getAnnotations(annotationType);
        }
    }
}
