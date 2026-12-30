package dev.langchain4j.cdi.agenticai.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Result;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.inject.Stereotype;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class AgentMetadataReaderTest {

    record Order(String id) {}

    private static List<String> stepNames(AgentMetadata metadata) {
        return metadata.steps().stream().map(step -> step.method().getName()).toList();
    }

    /** A container in which the agent has the given scope. */
    private static ContainerView container(Class<? extends Annotation> scope) {
        return () -> scope;
    }

    private static void assertSingleError(AgentMetadata metadata, String... fragments) {
        assertThat(metadata.errors()).hasSize(1);
        assertThat(metadata.errors().get(0)).contains(fragments);
        assertThat(metadata.isValid()).isFalse();
    }

    // ---------------------------------------------------------------- identity and scope

    @Agent
    static class OrderAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent(name = "billing", description = "Bills the orders")
    @ApplicationScoped
    static class NamedAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent
    @RequestScoped
    static class RequestScopedAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent
    @Dependent
    static class DependentAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Stereotype
    @ApplicationScoped
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Shared {}

    @Agent
    @Shared
    static class StereotypedAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Stereotype
    @RequestScoped
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface PerRequest {}

    @Stereotype
    @Shared
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface NestedShared {}

    @Agent
    @ApplicationScoped
    @PerRequest
    static class ScopeOverStereotypeAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @WorkflowScoped
    static class WorkflowScopedBase {}

    @Agent
    @ApplicationScoped
    static class ScopeOverInheritedAgent extends WorkflowScopedBase {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @ApplicationScoped
    static class ApplicationScopedBase {}

    @Agent
    @PerRequest
    static class InheritedScopeAgent extends ApplicationScopedBase {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent
    @NestedShared
    static class NestedStereotypeAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent
    @Shared
    @PerRequest
    static class ConflictingStereotypesAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent
    @Singleton
    static class SingletonAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent(name = "  spaced  ")
    static class SpacedNameAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    static class NotAnAgent {}

    @Nested
    class IdentityAndScope {

        @Test
        void theNameDefaultsToTheSimpleClassNameWithALowerCaseFirstLetter() {
            AgentMetadata metadata = AgentMetadataReader.read(OrderAgent.class);

            assertThat(metadata.agentClass()).isEqualTo(OrderAgent.class);
            assertThat(metadata.name()).isEqualTo("orderAgent");
            assertThat(metadata.description()).isEmpty();
            assertThat(metadata.errors()).isEmpty();
        }

        @Test
        void theNameAndDescriptionOfTheAnnotationAreUsed() {
            AgentMetadata metadata = AgentMetadataReader.read(NamedAgent.class);

            assertThat(metadata.name()).isEqualTo("billing");
            assertThat(metadata.description()).isEqualTo("Bills the orders");
        }

        @Test
        void anAgentWithoutScopeIsWorkflowScoped() {
            assertThat(AgentMetadataReader.read(OrderAgent.class).scope()).isEqualTo(WorkflowScoped.class);
        }

        @Test
        void theDeclaredScopeIsKept() {
            AgentMetadata metadata = AgentMetadataReader.read(NamedAgent.class);

            assertThat(metadata.scope()).isEqualTo(ApplicationScoped.class);
            assertThat(metadata.errors()).isEmpty();
        }

        @Test
        void aStereotypeWithAnotherScopeThanAgentNeedsTheScopeOnTheClass() {
            // @Agent is a stereotype whose default scope is @WorkflowScoped: with another stereotype that gives another
            // scope there is no default scope, and CDI requires the class to declare one
            assertSingleError(
                    AgentMetadataReader.read(StereotypedAgent.class),
                    "StereotypedAgent",
                    "stereotypes with several scopes",
                    "@ApplicationScoped",
                    "@WorkflowScoped");
        }

        @Test
        void aNormalScopeOtherThanWorkflowAndApplicationIsAnError() {
            AgentMetadata metadata = AgentMetadataReader.read(RequestScopedAgent.class);

            assertThat(metadata.scope()).isEqualTo(RequestScoped.class);
            assertSingleError(metadata, "RequestScopedAgent", "@RequestScoped");
        }

        @Test
        void aDependentAgentIsAnError() {
            assertSingleError(AgentMetadataReader.read(DependentAgent.class), "DependentAgent", "@Dependent");
        }

        @Test
        void theScopeOfTheClassWinsOverThatOfAStereotype() {
            AgentMetadata metadata = AgentMetadataReader.read(ScopeOverStereotypeAgent.class);

            assertThat(metadata.scope()).isEqualTo(ApplicationScoped.class);
            assertThat(metadata.errors()).isEmpty();
        }

        @Test
        void theScopeOfTheClassWinsOverAnInheritedOne() {
            AgentMetadata metadata = AgentMetadataReader.read(ScopeOverInheritedAgent.class);

            assertThat(metadata.scope()).isEqualTo(ApplicationScoped.class);
            assertThat(metadata.errors()).isEmpty();
        }

        @Test
        void anInheritedScopeWinsOverThatOfAStereotype() {
            AgentMetadata metadata = AgentMetadataReader.read(InheritedScopeAgent.class);

            assertThat(metadata.scope()).isEqualTo(ApplicationScoped.class);
            assertThat(metadata.errors()).isEmpty();
        }

        @Test
        void aStereotypeOfAStereotypeWithAnotherScopeThanAgentNeedsTheScopeOnTheClass() {
            // @Agent is a stereotype whose default scope is @WorkflowScoped: with another stereotype that gives another
            // scope there is no default scope, and CDI requires the class to declare one
            assertSingleError(
                    AgentMetadataReader.read(NestedStereotypeAgent.class),
                    "NestedStereotypeAgent",
                    "stereotypes with several scopes",
                    "@ApplicationScoped",
                    "@WorkflowScoped");
        }

        @Test
        void stereotypesWithDifferentScopesAreAnError() {
            AgentMetadata metadata = AgentMetadataReader.read(ConflictingStereotypesAgent.class);

            assertThat(metadata.errors()).hasSize(2);
            assertThat(metadata.errors())
                    .anySatisfy(error -> assertThat(error)
                            .contains("stereotypes with several scopes", "@ApplicationScoped", "@RequestScoped"));
            assertThat(metadata.errors()).anySatisfy(error -> assertThat(error).contains("is @RequestScoped"));
        }

        @Test
        void aPseudoScopeIsAnError() {
            assertSingleError(AgentMetadataReader.read(SingletonAgent.class), "SingletonAgent", "@Singleton");
        }

        @Test
        void theNameIsStripped() {
            assertThat(AgentMetadataReader.read(SpacedNameAgent.class).name()).isEqualTo("spaced");
        }

        @Test
        void theScopeTheContainerResolvedIsTheOneThatCounts() {
            // An extension made this agent, which declares no scope, application scoped
            AgentMetadata applicationScoped =
                    AgentMetadataReader.read(OrderAgent.class, container(ApplicationScoped.class));
            // And this one, which declares @ApplicationScoped, request scoped
            AgentMetadata requestScoped = AgentMetadataReader.read(NamedAgent.class, container(RequestScoped.class));

            assertThat(applicationScoped.scope()).isEqualTo(ApplicationScoped.class);
            assertThat(applicationScoped.errors()).isEmpty();
            assertThat(requestScoped.scope()).isEqualTo(RequestScoped.class);
            assertSingleError(requestScoped, "NamedAgent", "@RequestScoped");
        }

        @Test
        void theNameOfAnAgentCanBeReadAlone() {
            assertThat(AgentMetadataReader.agentName(OrderAgent.class)).isEqualTo("orderAgent");
            assertThat(AgentMetadataReader.agentName(NamedAgent.class)).isEqualTo("billing");
            assertThatThrownBy(() -> AgentMetadataReader.agentName(NotAnAgent.class))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void aClassThatIsNotAnAgentIsRefused() {
            assertThatThrownBy(() -> AgentMetadataReader.read(NotAnAgent.class))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("NotAnAgent");
        }
    }

    // ---------------------------------------------------------------- trigger

    @Agent
    static class ObservesSecondParameterAgent {
        @Trigger
        void onOrder(String note, @Observes Order order) {}
    }

    @Agent
    @ApplicationScoped
    static class AsyncTriggerAgent {
        @Trigger
        void onOrder(@ObservesAsync Order order) {}
    }

    @Agent
    static class PlainParameterTriggerAgent {
        @Trigger
        void onOrder(LargeLanguageModel llm, Order order, String note) {}
    }

    @Agent
    static class ModelOnlyTriggerAgent {
        @Trigger
        void onNothing(LargeLanguageModel llm) {}
    }

    @Agent
    static class ModelFirstTriggerAgent {
        @Trigger
        void onOrder(LargeLanguageModel llm, Order order) {}
    }

    @Agent
    static class IfExistsWorkflowAgent {
        @Trigger
        void onOrder(@Observes(notifyObserver = Reception.IF_EXISTS) Order order) {}
    }

    @Agent
    @ApplicationScoped
    static class IfExistsApplicationAgent {
        @Trigger
        void onOrder(@Observes(notifyObserver = Reception.IF_EXISTS) Order order) {}
    }

    @Agent
    static class NoTriggerAgent {
        @Action
        void act() {}
    }

    @Agent
    static class TwoTriggersAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Trigger
        void onText(@Observes String text) {}
    }

    @Agent
    static class TwoEventsAgent {
        @Trigger
        void onOrder(@Observes Order order, @Observes String text) {}
    }

    @Agent
    static class NoEventAgent {
        @Trigger
        void onNothing(LargeLanguageModel llm) {}
    }

    @Nested
    class TriggerMethods {

        @Test
        void theEventParameterIsTheObservedOne() {
            TriggerMethod trigger =
                    AgentMetadataReader.read(ObservesSecondParameterAgent.class).trigger();

            assertThat(trigger.method().getName()).isEqualTo("onOrder");
            assertThat(trigger.eventParameterIndex()).isEqualTo(1);
            assertThat(trigger.eventType()).isEqualTo(Order.class);
        }

        @Test
        void anAsynchronouslyObservedParameterIsTheEvent() {
            AgentMetadata metadata = AgentMetadataReader.read(AsyncTriggerAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.trigger().eventType()).isEqualTo(Order.class);
        }

        @Test
        void withoutObservesASingleParameterBesideTheModelIsTheEvent() {
            AgentMetadata metadata = AgentMetadataReader.read(ModelFirstTriggerAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.trigger().eventParameterIndex()).isEqualTo(1);
        }

        @Test
        void severalParametersThatCanBeTheEventAreAnError() {
            // By the class alone nothing tells the event from a bean
            assertSingleError(
                    AgentMetadataReader.read(PlainParameterTriggerAgent.class),
                    "onOrder(LargeLanguageModel, Order, String)",
                    "positions [2, 3]",
                    "@Observes");
            // The container is not asked which of them is a bean: an extension may add that bean later
            assertSingleError(
                    AgentMetadataReader.read(PlainParameterTriggerAgent.class, container(WorkflowScoped.class)),
                    "positions [2, 3]");
        }

        @Test
        void theOnlyParameterBesideTheModelIsTheEventEvenWhenItsClassIsABean() {
            // In a bean archive with the discovery mode "all", the class of an event is a bean
            AgentMetadata metadata =
                    AgentMetadataReader.read(ModelFirstTriggerAgent.class, container(WorkflowScoped.class));

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.trigger().eventParameterIndex()).isEqualTo(1);
        }

        @Test
        void aTriggerThatOnlyTakesTheModelHasNoEvent() {
            assertSingleError(AgentMetadataReader.read(ModelOnlyTriggerAgent.class), "no event parameter");
        }

        @Test
        void aConditionalTriggerOnAWorkflowScopedAgentIsAnError() {
            assertSingleError(AgentMetadataReader.read(IfExistsWorkflowAgent.class), "onOrder(Order)", "IF_EXISTS");
            assertThat(AgentMetadataReader.read(IfExistsApplicationAgent.class).errors())
                    .isEmpty();
        }

        @Test
        void anAgentWithoutTriggerIsAnError() {
            AgentMetadata metadata = AgentMetadataReader.read(NoTriggerAgent.class);

            assertThat(metadata.trigger()).isNull();
            assertSingleError(metadata, "NoTriggerAgent", "no @Trigger");
        }

        @Test
        void twoTriggersAreAnError() {
            AgentMetadata metadata = AgentMetadataReader.read(TwoTriggersAgent.class);

            assertThat(metadata.trigger()).isNull();
            assertSingleError(metadata, "several @Trigger", "onOrder(Order)", "onText(String)");
        }

        @Test
        void twoObservedParametersAreAnError() {
            assertSingleError(AgentMetadataReader.read(TwoEventsAgent.class), "onOrder(Order, String)", "one event");
        }

        @Test
        void aTriggerWithoutEventParameterIsAnError() {
            assertSingleError(
                    AgentMetadataReader.read(NoEventAgent.class), "onNothing(LargeLanguageModel)", "no event");
        }
    }

    // ---------------------------------------------------------------- order of the steps

    /** Declared like the anchored agent of the TCK: outcome first, the action before the decision, trigger last. */
    @Agent
    static class DeclarationOrderAgent {
        @Outcome
        void finish() {}

        @Action
        void zulu() {}

        @Decision
        boolean alpha() {
            return true;
        }

        @Action
        void mike(Order order) {}

        @Action
        void mike(String text) {}

        void helper() {}

        @Decision
        Result bravo() {
            return new Result(true, null);
        }

        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent
    static class OrderAttributeAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action(order = 3)
        void third() {}

        @Decision(order = 2)
        boolean second() {
            return true;
        }

        @Action(order = 1)
        void first() {}
    }

    @Agent
    static class PriorityAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action
        @Priority(30)
        void third() {}

        @Decision
        @Priority(20)
        boolean second() {
            return true;
        }

        @Action
        @Priority(10)
        void first() {}
    }

    @Agent
    static class PriorityOverOrderAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Priority(3)
        @Action(order = 1)
        void runsThird() {}

        @Priority(1)
        @Action(order = 3)
        void runsFirst() {}

        @Action(order = 2)
        void runsSecond() {}
    }

    @Agent
    static class SamePositionAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action(order = 2)
        void last() {}

        @Action(order = 1)
        void declaredFirst() {}

        @Action(order = 1)
        void declaredSecond() {}
    }

    @Agent
    static class MixedOrderingAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action(order = 1)
        void ordered() {}

        @Action
        void unordered() {}
    }

    @Agent
    static class ExplicitZeroAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action(order = 0)
        void zero() {}

        @Action(order = 2)
        void two() {}
    }

    @Agent
    static class PriorityZeroAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action(order = 1)
        void one() {}

        @Action
        @Priority(0)
        void zero() {}

        @Decision(order = -1)
        boolean minusOne() {
            return true;
        }
    }

    /** Loads a class the way a container that does not give access to class files would. */
    static Class<?> withoutClassFile(Class<?> type) throws ClassNotFoundException {
        String name = type.getName();
        String resource = name.replace('.', '/') + ".class";
        ClassLoader parent = type.getClassLoader();
        ClassLoader hiding = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String className, boolean resolve) throws ClassNotFoundException {
                if (!className.equals(name)) {
                    return super.loadClass(className, resolve);
                }
                synchronized (getClassLoadingLock(className)) {
                    Class<?> loaded = findLoadedClass(className);
                    if (loaded == null) {
                        try (InputStream stream = parent.getResourceAsStream(resource)) {
                            byte[] bytes = stream.readAllBytes();
                            loaded = defineClass(className, bytes, 0, bytes.length);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(className, e);
                        }
                    }
                    return loaded;
                }
            }

            @Override
            public InputStream getResourceAsStream(String resourceName) {
                return resourceName.equals(resource) ? null : super.getResourceAsStream(resourceName);
            }
        };
        Class<?> hidden = hiding.loadClass(name);
        assertThat(hidden).isNotSameAs(type);
        assertThat(MethodDeclarationOrder.declaredMethods(hidden).inDeclarationOrder())
                .isFalse();
        return hidden;
    }

    @Nested
    class StepOrder {

        @Test
        void stepsRunInDeclarationOrderWhenNoneIsOrdered() {
            AgentMetadata metadata = AgentMetadataReader.read(DeclarationOrderAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(stepNames(metadata)).containsExactly("zulu", "alpha", "mike", "mike", "bravo");
            assertThat(metadata.steps().get(2).method().getParameterTypes()).containsExactly(Order.class);
            assertThat(metadata.steps().get(3).method().getParameterTypes()).containsExactly(String.class);
            assertThat(metadata.steps())
                    .extracting(PhaseMethod::phase)
                    .containsExactly(Phase.ACTION, Phase.DECISION, Phase.ACTION, Phase.ACTION, Phase.DECISION);
            assertThat(metadata.outcome().method().getName()).isEqualTo("finish");
            assertThat(metadata.trigger().method().getName()).isEqualTo("onOrder");
        }

        @Test
        void theOrderAttributeIsHonoured() {
            assertThat(stepNames(AgentMetadataReader.read(OrderAttributeAgent.class)))
                    .containsExactly("first", "second", "third");
        }

        @Test
        void thePriorityIsHonoured() {
            assertThat(stepNames(AgentMetadataReader.read(PriorityAgent.class)))
                    .containsExactly("first", "second", "third");
        }

        @Test
        void thePriorityWinsOverTheOrderAndBothAreComparedTogether() {
            AgentMetadata metadata = AgentMetadataReader.read(PriorityOverOrderAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(stepNames(metadata)).containsExactly("runsFirst", "runsSecond", "runsThird");
        }

        @Test
        void stepsWithTheSamePositionRunInDeclarationOrder() {
            assertThat(stepNames(AgentMetadataReader.read(SamePositionAgent.class)))
                    .containsExactly("declaredFirst", "declaredSecond", "last");
        }

        @Test
        void anOrderOfZeroIsNoOrderAndTheErrorSaysSo() {
            assertSingleError(
                    AgentMetadataReader.read(ExplicitZeroAgent.class),
                    "two()",
                    "zero()",
                    "0 is the default",
                    "@Priority");
        }

        @Test
        void aPriorityOfZeroIsAnOrderAndNegativePositionsComeFirst() {
            AgentMetadata metadata = AgentMetadataReader.read(PriorityZeroAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(stepNames(metadata)).containsExactly("minusOne", "zero", "one");
        }

        @Test
        void stepsThatRelyOnADeclarationOrderThatCannotBeReadAreAnError() throws Exception {
            assertSingleError(
                    AgentMetadataReader.read(withoutClassFile(HiddenUnorderedAgent.class)),
                    "HiddenUnorderedAgent",
                    "cannot be read",
                    "first()",
                    "second()",
                    "@Priority");
            assertSingleError(AgentMetadataReader.read(withoutClassFile(HiddenTiedAgent.class)), "cannot be read");
        }

        @Test
        void anUnreadableDeclarationOrderDoesNotMatterWhenNoStepReliesOnIt() throws Exception {
            AgentMetadata ordered = AgentMetadataReader.read(withoutClassFile(HiddenOrderedAgent.class));
            AgentMetadata single = AgentMetadataReader.read(withoutClassFile(HiddenSingleStepAgent.class));

            assertThat(ordered.errors()).isEmpty();
            assertThat(stepNames(ordered)).containsExactly("first", "second");
            assertThat(single.errors()).isEmpty();
            assertThat(stepNames(single)).containsExactly("only");
        }

        @Test
        void orderingSomeStepsAndNotTheOthersIsAnError() {
            assertSingleError(
                    AgentMetadataReader.read(MixedOrderingAgent.class),
                    "MixedOrderingAgent",
                    "ordered()",
                    "unordered()");
        }
    }

    // ---------------------------------------------------------------- outcome, handlers, phases

    @Agent
    static class ReturningOutcomeAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Outcome
        String finish() {
            return "done";
        }
    }

    @Agent
    static class TwoOutcomesAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Outcome
        void finish() {}

        @Outcome
        void finishAgain() {}
    }

    @Agent
    static class HandlersAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @OnException
        void onState(IllegalStateException e, Order order) {}

        @OnException
        void onAny(Throwable e) {}
    }

    @Agent
    static class BadHandlersAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @OnException
        String returning(RuntimeException e) {
            return "";
        }

        @OnException
        void withoutException(Order order) {}

        @OnException
        void withoutParameter() {}
    }

    @Agent
    static class SameHandlerTwiceAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @OnException
        void first(IllegalStateException e) {}

        @OnException
        void second(IllegalStateException e, Order order) {}
    }

    static class HandlingBase {
        @OnException
        void onState(IllegalStateException e) {}

        @OnException
        void onAny(Exception e) {}
    }

    @Agent
    static class HandlingAgent extends HandlingBase {
        @Trigger
        void onOrder(@Observes Order order) {}

        @OnException
        void onMyState(IllegalStateException e) {}
    }

    @Agent
    static class TwoPhasesOnOneMethodAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action
        @Decision
        boolean both() {
            return true;
        }
    }

    @Agent
    static class ObservingWorkflowAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        void onText(@Observes String text) {}
    }

    @Agent
    @ApplicationScoped
    static class ObservingApplicationAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        void onText(@Observes String text) {}
    }

    @Nested
    class OutcomeHandlersAndPhases {

        @Test
        void anAgentNeedsNothingButATrigger() {
            AgentMetadata metadata = AgentMetadataReader.read(OrderAgent.class);

            assertThat(metadata.steps()).isEmpty();
            assertThat(metadata.outcome()).isNull();
            assertThat(metadata.exceptionHandlers()).isEmpty();
            assertThat(metadata.isValid()).isTrue();
        }

        @Test
        void anOutcomeThatReturnsAValueIsAnError() {
            assertSingleError(AgentMetadataReader.read(ReturningOutcomeAgent.class), "finish()", "void");
        }

        @Test
        void twoOutcomesAreAnError() {
            AgentMetadata metadata = AgentMetadataReader.read(TwoOutcomesAgent.class);

            assertThat(metadata.outcome()).isNull();
            assertSingleError(metadata, "several @Outcome", "finish()", "finishAgain()");
        }

        @Test
        void aHandlerHandlesTheTypeOfItsFirstParameter() {
            AgentMetadata metadata = AgentMetadataReader.read(HandlersAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.exceptionHandlers())
                    .extracting(handler -> handler.method().getName(), ExceptionHandlerMethod::exceptionType)
                    .containsExactly(tuple("onState", IllegalStateException.class), tuple("onAny", Throwable.class));
        }

        @Test
        void aHandlerReturnsVoidAndTakesAnExceptionFirst() {
            AgentMetadata metadata = AgentMetadataReader.read(BadHandlersAgent.class);

            assertThat(metadata.errors()).hasSize(3);
            assertThat(metadata.errors())
                    .anySatisfy(
                            error -> assertThat(error).contains("returning(RuntimeException)", "@OnException", "void"));
            assertThat(metadata.errors())
                    .anySatisfy(error -> assertThat(error).contains("withoutException(Order)", "first parameter"));
            assertThat(metadata.errors())
                    .anySatisfy(error -> assertThat(error).contains("withoutParameter()", "first parameter"));
        }

        @Test
        void twoHandlersOfAClassForTheSameExceptionAreAnError() {
            assertSingleError(
                    AgentMetadataReader.read(SameHandlerTwiceAgent.class),
                    "first(IllegalStateException)",
                    "second(IllegalStateException, Order)",
                    "both handle java.lang.IllegalStateException");
        }

        @Test
        void theHandlerOfASubclassReplacesTheInheritedOneForTheSameException() {
            AgentMetadata metadata = AgentMetadataReader.read(HandlingAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.exceptionHandlers())
                    .extracting(handler -> handler.method().getName())
                    .containsExactlyInAnyOrder("onMyState", "onAny");
        }

        @Test
        void aMethodIsAtMostOnePhase() {
            AgentMetadata metadata = AgentMetadataReader.read(TwoPhasesOnOneMethodAgent.class);

            assertThat(metadata.steps()).isEmpty();
            assertSingleError(metadata, "both()", "several phases", "DECISION", "ACTION");
        }

        @Test
        void aWorkflowScopedAgentCannotObserveEventsOutsideItsTrigger() {
            assertSingleError(
                    AgentMetadataReader.read(ObservingWorkflowAgent.class), "onText(String)", "observer method");
        }

        @Test
        void anApplicationScopedAgentCanObserveOtherEvents() {
            assertThat(AgentMetadataReader.read(ObservingApplicationAgent.class).errors())
                    .isEmpty();
        }
    }

    // ---------------------------------------------------------------- inheritance

    static class BaseActionAgent {
        @Action
        public void act() {}
    }

    @Agent
    static class InheritingAgent extends BaseActionAgent {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Action
        public void ownAction() {}
    }

    @Agent
    static class OverridingAgent extends BaseActionAgent {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Override
        public void act() {}
    }

    static class BaseTriggerOutcomeAgent {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Outcome
        public void finish() {}
    }

    @Agent
    static class ReannotatingAgent extends BaseTriggerOutcomeAgent {
        @Override
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Override
        @Outcome
        public void finish() {}
    }

    @Agent
    static class SecondOutcomeAgent extends BaseTriggerOutcomeAgent {
        @Outcome
        public void finishToo() {}
    }

    abstract static class GenericBase<T> {
        @Action
        public void act(T value) {}
    }

    @Agent
    static class GenericAgent extends GenericBase<String> {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Override
        @Action
        public void act(String value) {}
    }

    static class PrivateBase {
        @Action
        private void act() {}
    }

    @Agent
    static class PrivateShadowAgent extends PrivateBase {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action
        private void act() {}
    }

    /** Not public, with public methods: the compiler adds bridge methods for them to its public subclasses. */
    static class HiddenBase {
        @Action
        public void act() {}

        @Outcome
        public void finish() {}
    }

    @Agent
    public static class PublicAgent extends HiddenBase {
        @Trigger
        public void onOrder(@Observes Order order) {}
    }

    static class GatedBase {
        @Decision
        public boolean check() {
            return true;
        }

        @Action
        public void act() {}
    }

    @Agent
    static class RefinedGateAgent extends GatedBase {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Action
        public void after() {}

        @Override
        @Decision
        public boolean check() {
            return false;
        }
    }

    static class TopAgent {
        @Action
        public void act() {}
    }

    static class MiddleAgent extends TopAgent {}

    @Agent
    static class BottomAgent extends MiddleAgent {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Override
        public void act() {}
    }

    static class Producer {
        @Action
        public Object make() {
            return null;
        }
    }

    @Agent
    static class CovariantAgent extends Producer {
        @Trigger
        public void onOrder(@Observes Order order) {}

        @Override
        @Action
        public String make() {
            return "made";
        }
    }

    @Nested
    class Inheritance {

        @Test
        void inheritedPhasesParticipateBeforeThoseOfTheSubclass() {
            AgentMetadata metadata = AgentMetadataReader.read(InheritingAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(stepNames(metadata)).containsExactly("act", "ownAction");
            assertThat(metadata.steps().get(0).method().getDeclaringClass()).isEqualTo(BaseActionAgent.class);
        }

        @Test
        void anOverrideThatIsNotAnnotatedDoesNotParticipate() {
            AgentMetadata metadata = AgentMetadataReader.read(OverridingAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.steps()).isEmpty();
        }

        @Test
        void annotatedOverridesReplaceTheInheritedPhases() {
            AgentMetadata metadata = AgentMetadataReader.read(ReannotatingAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.trigger().method().getDeclaringClass()).isEqualTo(ReannotatingAgent.class);
            assertThat(metadata.outcome().method().getDeclaringClass()).isEqualTo(ReannotatingAgent.class);
        }

        @Test
        void anInheritedOutcomeAndADeclaredOneAreTwoOutcomes() {
            assertSingleError(
                    AgentMetadataReader.read(SecondOutcomeAgent.class), "several @Outcome", "finish()", "finishToo()");
        }

        @Test
        void aGenericOverrideCountsOnce() {
            AgentMetadata metadata = AgentMetadataReader.read(GenericAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.steps()).hasSize(1);
            assertThat(metadata.steps().get(0).method().getParameterTypes()).containsExactly(String.class);
            assertThat(metadata.steps().get(0).method().isBridge()).isFalse();
        }

        @Test
        void phasesInheritedThroughACompilerBridgeParticipate() {
            // What makes the case: the public agent has bridge methods standing for the methods it inherits
            assertThat(PublicAgent.class.getDeclaredMethods())
                    .filteredOn(Method::isBridge)
                    .extracting(Method::getName)
                    .contains("act", "finish");

            AgentMetadata metadata = AgentMetadataReader.read(PublicAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.steps()).hasSize(1);
            assertThat(metadata.steps().get(0).method().getDeclaringClass()).isEqualTo(HiddenBase.class);
            assertThat(metadata.outcome().method().getDeclaringClass()).isEqualTo(HiddenBase.class);
        }

        @Test
        void aStepThatOverridesAStepRunsInItsPlace() {
            AgentMetadata metadata = AgentMetadataReader.read(RefinedGateAgent.class);

            assertThat(metadata.errors()).isEmpty();
            // The decision still gates the inherited action
            assertThat(stepNames(metadata)).containsExactly("check", "act", "after");
            assertThat(metadata.steps().get(0).method().getDeclaringClass()).isEqualTo(RefinedGateAgent.class);
        }

        @Test
        void anOverrideTwoLevelsDownReplacesTheInheritedPhase() {
            AgentMetadata metadata = AgentMetadataReader.read(BottomAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.steps()).isEmpty();
        }

        @Test
        void anOverrideWithAMoreSpecificReturnTypeCountsOnce() {
            AgentMetadata metadata = AgentMetadataReader.read(CovariantAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.steps()).hasSize(1);
            assertThat(metadata.steps().get(0).method().getReturnType()).isEqualTo(String.class);
        }

        @Test
        void aPrivateMethodIsNotOverridden() {
            AgentMetadata metadata = AgentMetadataReader.read(PrivateShadowAgent.class);

            assertThat(metadata.errors()).isEmpty();
            assertThat(metadata.steps())
                    .extracting(step -> step.method().getDeclaringClass().getSimpleName())
                    .containsExactly("PrivateBase", "PrivateShadowAgent");
        }
    }
}
