package dev.langchain4j.cdi.agenticai.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.Priority;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.inject.spi.ObserverMethod;
import jakarta.inject.Named;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AgentMetadataTest {

    static class SampleAgent {
        void onEvent(String ignored, Integer event) {}

        void act() {}

        void onList(List<String> event) {}

        void onObserved(
                @Observes(notifyObserver = Reception.IF_EXISTS, during = TransactionPhase.AFTER_SUCCESS)
                        @Named("urgent")
                        @Priority(7)
                        String event) {}

        void onAsync(@ObservesAsync(notifyObserver = Reception.IF_EXISTS) String event) {}

        void onError(IllegalStateException e) {}
    }

    private static Method method(String name, Class<?>... parameterTypes) throws NoSuchMethodException {
        return SampleAgent.class.getDeclaredMethod(name, parameterTypes);
    }

    @Test
    void listsAreCopiedSoTheMetadataCannotChange() throws Exception {
        List<PhaseMethod> steps = new ArrayList<>(List.of(new PhaseMethod(Phase.ACTION, method("act"))));
        AgentMetadata metadata = new AgentMetadata(
                SampleAgent.class,
                "sampleAgent",
                "",
                WorkflowScoped.class,
                new TriggerMethod(method("onEvent", String.class, Integer.class), 1),
                steps,
                null,
                List.of(),
                List.of());

        steps.clear();

        assertThat(metadata.steps()).hasSize(1);
        assertThatThrownBy(() -> metadata.steps().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThat(metadata.isValid()).isTrue();
    }

    @Test
    void anAgentWithErrorsIsNotValid() {
        AgentMetadata metadata = new AgentMetadata(
                SampleAgent.class,
                "sampleAgent",
                "",
                WorkflowScoped.class,
                null,
                List.of(),
                null,
                List.of(),
                List.of("SampleAgent declares no @Trigger method"));

        assertThat(metadata.isValid()).isFalse();
    }

    @Test
    void theEventTypeIsThatOfTheEventParameter() throws Exception {
        TriggerMethod trigger = new TriggerMethod(method("onEvent", String.class, Integer.class), 1);

        assertThat(trigger.eventType()).isEqualTo(Integer.class);
        assertThat(trigger.asPhaseMethod()).isEqualTo(new PhaseMethod(Phase.TRIGGER, trigger.method()));
    }

    @Test
    void theEventTypeKeepsItsTypeArguments() throws Exception {
        TriggerMethod trigger = new TriggerMethod(SampleAgent.class.getDeclaredMethod("onList", List.class), 0);

        assertThat(trigger.eventType().getTypeName()).isEqualTo("java.util.List<java.lang.String>");
    }

    @Test
    void aPlainEventParameterIsObservedLikeADefaultObserver() throws Exception {
        TriggerMethod trigger = new TriggerMethod(method("onEvent", String.class, Integer.class), 1);

        assertThat(trigger.qualifiers()).isEmpty();
        assertThat(trigger.async()).isFalse();
        assertThat(trigger.reception()).isEqualTo(Reception.ALWAYS);
        assertThat(trigger.transactionPhase()).isEqualTo(TransactionPhase.IN_PROGRESS);
        assertThat(trigger.priority()).isEqualTo(ObserverMethod.DEFAULT_PRIORITY);
    }

    @Test
    void theObserverAttributesAreThoseOfTheEventParameter() throws Exception {
        TriggerMethod trigger = new TriggerMethod(SampleAgent.class.getDeclaredMethod("onObserved", String.class), 0);

        assertThat(trigger.qualifiers()).containsExactly(NamedLiteral.of("urgent"));
        assertThat(trigger.async()).isFalse();
        assertThat(trigger.reception()).isEqualTo(Reception.IF_EXISTS);
        assertThat(trigger.transactionPhase()).isEqualTo(TransactionPhase.AFTER_SUCCESS);
        assertThat(trigger.priority()).isEqualTo(7);
    }

    @Test
    void anAsynchronousTriggerIsRecognised() throws Exception {
        TriggerMethod trigger = new TriggerMethod(SampleAgent.class.getDeclaredMethod("onAsync", String.class), 0);

        assertThat(trigger.async()).isTrue();
        assertThat(trigger.reception()).isEqualTo(Reception.IF_EXISTS);
        assertThat(trigger.transactionPhase()).isEqualTo(TransactionPhase.IN_PROGRESS);
    }

    @Test
    void theEventParameterMustExist() throws Exception {
        Method onEvent = method("onEvent", String.class, Integer.class);

        assertThatThrownBy(() -> new TriggerMethod(onEvent, 2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TriggerMethod(onEvent, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anAgentWithoutTriggerMustSayWhy() {
        assertThatThrownBy(() -> new AgentMetadata(
                        SampleAgent.class,
                        "sampleAgent",
                        "",
                        WorkflowScoped.class,
                        null,
                        List.of(),
                        null,
                        List.of(),
                        List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("SampleAgent");
    }

    @Test
    void aHandlerIsInvokedLikeAnyPhase() throws Exception {
        Method onError = method("onError", IllegalStateException.class);
        ExceptionHandlerMethod handler = new ExceptionHandlerMethod(onError, IllegalStateException.class);

        assertThat(handler.asPhaseMethod()).isEqualTo(new PhaseMethod(Phase.EXCEPTION_HANDLER, onError));
    }
}
