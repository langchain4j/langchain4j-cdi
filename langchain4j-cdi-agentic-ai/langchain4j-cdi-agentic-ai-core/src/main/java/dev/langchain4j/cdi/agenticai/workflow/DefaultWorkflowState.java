package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.WorkflowState;
import jakarta.ai.agent.Result;
import java.lang.invoke.MethodType;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The state of a run. Written by the engine, on the thread of the run. */
final class DefaultWorkflowState implements WorkflowState {

    /**
     * A value of the workflow.
     *
     * @param value the value
     * @param declaredType the type it was declared with: the event type of the trigger, the return type of the phase;
     *     {@code null} when it is not known, as for the details of a {@link Result}
     */
    private record Entry(Object value, Type declaredType) {}

    private final Entry event;
    private final List<Entry> results = new ArrayList<>();
    private Status status = Status.RUNNING;

    DefaultWorkflowState(Object event, Type eventType) {
        this.event = new Entry(event, eventType);
    }

    /** @return the state of a workflow that did not start */
    static DefaultWorkflowState skipped(Object event) {
        DefaultWorkflowState state = new DefaultWorkflowState(event, null);
        state.status = Status.SKIPPED;
        return state;
    }

    /**
     * Records what a phase returned: nothing for {@code null}, and a {@link Result} followed by its details.
     *
     * @param value what the phase returned
     * @param declaredType the return type of the phase
     */
    void add(Object value, Type declaredType) {
        if (value == null) {
            return;
        }
        results.add(new Entry(value, declaredType));
        if (value instanceof Result result && result.details() != null) {
            results.add(new Entry(result.details(), null));
        }
    }

    /** Ends the workflow. The first status it ends with is the one that stays. */
    void end(Status ending) {
        if (status == Status.RUNNING) {
            status = ending;
        }
    }

    @Override
    public Object event() {
        return event.value();
    }

    @Override
    public List<Object> results() {
        return results.stream().map(Entry::value).toList();
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public <T> Optional<T> find(Class<T> type) {
        // The value found for int.class is an Integer, which int.class cannot cast
        @SuppressWarnings("unchecked")
        Class<T> boxed = (Class<T>) MethodType.methodType(type).wrap().returnType();
        return find((Type) type).map(boxed::cast);
    }

    /**
     * Looks up a value for a parameter: the event when it suits the type of the parameter, else the most recent result
     * that does.
     *
     * <p>A value suits a type when it is an instance of its class. When the type is parameterized, a value declared
     * with the same generic class and other type arguments does not suit it: a {@code List<String>} that a phase
     * returned is not given to a {@code List<Order>} parameter. Type arguments are not looked at any further than that.
     */
    Optional<Object> find(Type type) {
        Class<?> rawType = rawType(type);
        if (rawType == null) {
            return Optional.empty();
        }
        if (suits(event, type, rawType)) {
            return Optional.of(event.value());
        }
        for (int i = results.size() - 1; i >= 0; i--) {
            if (suits(results.get(i), type, rawType)) {
                return Optional.of(results.get(i).value());
            }
        }
        return Optional.empty();
    }

    private static boolean suits(Entry entry, Type type, Class<?> rawType) {
        if (!rawType.isInstance(entry.value())) {
            return false;
        }
        if (type instanceof ParameterizedType wanted
                && entry.declaredType() instanceof ParameterizedType declared
                && wanted.getRawType().equals(declared.getRawType())) {
            Type[] wantedArguments = wanted.getActualTypeArguments();
            Type[] declaredArguments = declared.getActualTypeArguments();
            for (int i = 0; i < wantedArguments.length; i++) {
                // Wildcards and type variables are not compared: only two different actual types are a mismatch
                if (isActual(wantedArguments[i])
                        && isActual(declaredArguments[i])
                        && !wantedArguments[i].equals(declaredArguments[i])) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isActual(Type type) {
        return type instanceof Class || type instanceof ParameterizedType || type instanceof GenericArrayType;
    }

    /** @return the class of a type, the wrapper class for a primitive type; {@code null} for a type without class */
    private static Class<?> rawType(Type type) {
        if (type instanceof Class<?> clazz) {
            return MethodType.methodType(clazz).wrap().returnType();
        }
        if (type instanceof ParameterizedType parameterized) {
            return (Class<?>) parameterized.getRawType();
        }
        if (type instanceof GenericArrayType array) {
            Class<?> component = rawType(array.getGenericComponentType());
            return component == null ? null : component.arrayType();
        }
        return null;
    }
}
