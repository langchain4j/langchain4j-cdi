package dev.langchain4j.cdi.agenticai.portableextension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.cdi.agenticai.llm.LangChain4jLargeLanguageModel;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.ObserverException;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.inject.Alternative;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.Stereotype;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.inject.spi.AfterBeanDiscovery;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.DefinitionException;
import jakarta.enterprise.inject.spi.DeploymentException;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Qualifier;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InterceptorBinding;
import jakarta.interceptor.InvocationContext;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The portable extension on Weld: workflows are started by firing CDI events, as an application does. */
class AgenticAiPortableExtensionTest {

    // ------------------------------------------------------------------ infrastructure

    @ApplicationScoped
    static class Trace {
        private final List<String> entries = Collections.synchronizedList(new ArrayList<>());

        void add(String entry) {
            entries.add(entry);
        }

        List<String> entries() {
            return List.copyOf(entries);
        }
    }

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.PARAMETER, ElementType.FIELD})
    @interface Urgent {}

    @InterceptorBinding
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.METHOD})
    @interface Traced {}

    @Traced
    @Interceptor
    @Priority(Interceptor.Priority.APPLICATION)
    static class TracedInterceptor {
        @Inject
        Trace trace;

        @AroundInvoke
        Object around(InvocationContext context) throws Exception {
            trace.add("before:" + context.getMethod().getName());
            try {
                return context.proceed();
            } finally {
                trace.add("after:" + context.getMethod().getName());
            }
        }
    }

    private WeldContainer container;

    private WeldContainer start(Class<?>... beanClasses) {
        container = new Weld()
                .disableDiscovery()
                .addExtension(new AgenticAiPortableExtension())
                .addBeanClass(Trace.class)
                .addBeanClasses(beanClasses)
                .initialize();
        return container;
    }

    private List<String> trace() {
        return container.select(Trace.class).get().entries();
    }

    private <T> void fire(T event, java.lang.annotation.Annotation... qualifiers) {
        @SuppressWarnings("unchecked")
        Class<T> type = (Class<T>) event.getClass();
        container.event().select(type, qualifiers).fire(event);
    }

    @AfterEach
    void stopContainer() {
        if (container != null) {
            container.close();
        }
    }

    // ------------------------------------------------------------------ discovery, scope, name

    record Order(String id) {}

    /** No scope, no name: the way the specification's examples are written. */
    @Agent
    static class ReviewAgent {
        static final AtomicInteger CREATED = new AtomicInteger();
        static final AtomicInteger DESTROYED = new AtomicInteger();

        @Inject
        Trace trace;

        @PostConstruct
        void created() {
            CREATED.incrementAndGet();
        }

        @PreDestroy
        void destroyed() {
            DESTROYED.incrementAndGet();
        }

        @Trigger
        String onOrder(@Observes Order order) {
            trace.add("trigger:" + order.id());
            return "reviewed " + order.id();
        }

        @Decision
        boolean worthIt(Order order) {
            trace.add("decision");
            return !order.id().isEmpty();
        }

        @Action
        void act(String review) {
            trace.add("action:" + review);
        }

        @Outcome
        void finish() {
            trace.add("outcome");
        }
    }

    @Test
    void anEventRunsTheWorkflowOfAnAgentThatDeclaresNoScope() {
        ReviewAgent.CREATED.set(0);
        ReviewAgent.DESTROYED.set(0);
        start(ReviewAgent.class);

        fire(new Order("1"));
        fire(new Order("2"));

        assertThat(trace())
                .containsExactly(
                        "trigger:1",
                        "decision",
                        "action:reviewed 1",
                        "outcome",
                        "trigger:2",
                        "decision",
                        "action:reviewed 2",
                        "outcome");
        // Workflow scoped: one instance for each event
        assertThat(ReviewAgent.CREATED).hasValue(2);
        assertThat(ReviewAgent.DESTROYED).hasValue(2);
    }

    @Test
    void anAgentWithoutScopeIsWorkflowScopedAndNamedAfterItsClass() {
        BeanManager beanManager = start(ReviewAgent.class).getBeanManager();

        Bean<?> bean = beanManager.resolve(beanManager.getBeans(ReviewAgent.class));

        assertThat(bean.getScope()).isEqualTo(WorkflowScoped.class);
        assertThat(bean.getName()).isEqualTo("reviewAgent");
        assertThat(beanManager.getBeans("reviewAgent")).containsExactly(bean);
    }

    @Agent(name = "billing")
    @ApplicationScoped
    static class BillingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {
            trace.add("billing:" + order.id());
        }
    }

    @Agent(name = "ignored")
    @Named("shipping")
    @ApplicationScoped
    static class ShippingAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Test
    void theScopeAndTheBeanNameOfAnAgentAreKeptAndTheAgentNameIsItsDefaultBeanName() {
        BeanManager beanManager = start(BillingAgent.class, ShippingAgent.class).getBeanManager();

        Bean<?> billing = beanManager.resolve(beanManager.getBeans(BillingAgent.class));
        Bean<?> shipping = beanManager.resolve(beanManager.getBeans(ShippingAgent.class));

        assertThat(billing.getScope()).isEqualTo(ApplicationScoped.class);
        assertThat(billing.getName()).isEqualTo("billing");
        assertThat(shipping.getName()).isEqualTo("shipping");
    }

    @Test
    void theTriggerOfAnApplicationScopedAgentRunsOnceForAnEvent() {
        start(BillingAgent.class);

        fire(new Order("1"));

        // Once: the container does not also notify the method as an observer of its own
        assertThat(trace()).containsExactly("billing:1");
    }

    @Test
    void severalAgentsCanBeTriggeredByTheSameEvent() {
        start(BillingAgent.class, ReviewAgent.class);

        fire(new Order("1"));

        assertThat(trace())
                .containsExactlyInAnyOrder("billing:1", "trigger:1", "decision", "action:reviewed 1", "outcome");
    }

    // ------------------------------------------------------------------ triggers

    record Parcel(String id) {}

    @Agent
    static class PlainParameterAgent {
        @Inject
        Trace trace;

        @Trigger
        void onParcel(Parcel parcel) {
            trace.add("parcel:" + parcel.id());
        }
    }

    @Test
    void aTriggerDoesNotNeedTheObservesAnnotation() {
        start(PlainParameterAgent.class);

        fire(new Parcel("p1"));

        assertThat(trace()).containsExactly("parcel:p1");
    }

    @ApplicationScoped
    static class Labels {
        String label(Parcel parcel) {
            return "label of " + parcel.id();
        }
    }

    @Agent
    static class BeanAndEventAgent {
        @Inject
        Trace trace;

        @Trigger
        void onParcel(Labels labels, @Observes Parcel parcel, LargeLanguageModel model) {
            trace.add(labels.label(parcel));
        }
    }

    @Test
    void theOtherParametersOfATriggerReceiveBeans() {
        start(BeanAndEventAgent.class, Labels.class);

        fire(new Parcel("p1"));

        assertThat(trace()).containsExactly("label of p1");
    }

    @Agent
    static class UnmarkedEventAgent {
        @Trigger
        void onParcel(Labels labels, Parcel parcel) {}
    }

    @Test
    void aTriggerWithABeanParameterNeedsObservesOnItsEvent() {
        // Which parameter is a bean is not guessed: a bean that an extension adds is not known when agents are read
        assertThatThrownBy(() -> start(UnmarkedEventAgent.class, Labels.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("several parameters that can be the event")
                .hasMessageContaining("@Observes");
    }

    @Agent
    static class TwoEventsAgent {
        @Trigger
        void onParcel(Parcel parcel, Order order) {}
    }

    @Test
    void aTriggerWithSeveralParametersThatAreNotBeansIsADeploymentProblem() {
        assertThatThrownBy(() -> start(TwoEventsAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("onParcel(Parcel, Order)")
                .hasMessageContaining("@Observes");
    }

    @Agent
    static class UrgentAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes @Urgent Order order) {
            trace.add("urgent:" + order.id());
        }
    }

    @Test
    void aTriggerWithQualifiersOnlyReceivesTheEventsThatHaveThem() {
        start(UrgentAgent.class);

        fire(new Order("plain"));
        fire(new Order("urgent"), new jakarta.enterprise.util.AnnotationLiteral<Urgent>() {});

        assertThat(trace()).containsExactly("urgent:urgent");
    }

    record Later(String id) {}

    @Agent
    static class AsyncAgent {
        @Inject
        Trace trace;

        @Trigger
        void onLater(@ObservesAsync Later later) {
            trace.add("async:" + later.id() + " on " + Thread.currentThread().getName());
        }
    }

    @Test
    void anAsynchronousTriggerRunsTheWorkflowForAnEventFiredAsynchronously() throws Exception {
        start(AsyncAgent.class);

        fire(new Later("sync"));
        container
                .event()
                .select(Later.class)
                .fireAsync(new Later("async"))
                .toCompletableFuture()
                .get(20, TimeUnit.SECONDS);

        assertThat(trace()).hasSize(1);
        assertThat(trace().get(0)).startsWith("async:async on ");
        assertThat(trace().get(0))
                .doesNotEndWith(" on " + Thread.currentThread().getName());
    }

    @Agent
    @ApplicationScoped
    static class IfExistsAgent {
        @Inject
        Trace trace;

        void touch() {}

        @Trigger
        void onOrder(@Observes(notifyObserver = Reception.IF_EXISTS) Order order) {
            trace.add("if exists:" + order.id());
        }
    }

    @Test
    void aConditionalTriggerWaitsForTheAgentToExist() {
        start(IfExistsAgent.class);

        fire(new Order("early"));
        container.select(IfExistsAgent.class).get().touch();
        fire(new Order("late"));

        assertThat(trace()).containsExactly("if exists:late");
    }

    // ------------------------------------------------------------------ failures, interceptors, nesting

    static class DomainException extends RuntimeException {
        DomainException(String message) {
            super(message);
        }
    }

    @Agent
    @Traced
    static class FragileAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {
            trace.add("trigger");
        }

        @Action
        void act(Order order) {
            trace.add("action");
            throw new DomainException(order.id());
        }

        @Outcome
        void finish() {
            trace.add("outcome");
        }

        @OnException
        void onDomain(DomainException e) {
            trace.add("handler:" + e.getMessage());
            if (e.getMessage().equals("fatal")) {
                throw e;
            }
        }
    }

    @Test
    void theHandlersAndTheInterceptorsOfTheAgentApplyToAWorkflowStartedByAnEvent() {
        start(FragileAgent.class, TracedInterceptor.class);

        fire(new Order("minor"));

        assertThat(trace())
                .containsExactly(
                        "before:onOrder",
                        "trigger",
                        "after:onOrder",
                        "before:act",
                        "action",
                        "after:act",
                        "before:onDomain",
                        "handler:minor",
                        "after:onDomain",
                        "before:finish",
                        "outcome",
                        "after:finish");
    }

    @Test
    void aFailedWorkflowFailsTheFiringOfTheEventWithAnObserverException() {
        start(FragileAgent.class, TracedInterceptor.class);

        assertThatThrownBy(() -> fire(new Order("fatal")))
                .isInstanceOf(ObserverException.class)
                .cause()
                .isInstanceOf(DomainException.class)
                .hasMessage("fatal");
    }

    record Step(int number) {}

    @Agent
    static class ChainAgent {
        @Inject
        Trace trace;

        @Inject
        Event<Step> steps;

        @Trigger
        void onStep(@Observes Step step) {
            trace.add("start " + step.number());
        }

        @Action
        void act(Step step) {
            if (step.number() < 3) {
                // The workflow this starts runs to its end before this action goes on
                steps.fire(new Step(step.number() + 1));
            }
        }

        @Outcome
        void finish(Step step) {
            trace.add("end " + step.number());
        }
    }

    @Test
    void aPhaseThatFiresAnEventStartsAWorkflowThatEndsBeforeThePhaseGoesOn() {
        start(ChainAgent.class);

        fire(new Step(1));

        assertThat(trace()).containsExactly("start 1", "start 2", "start 3", "end 3", "end 2", "end 1");
    }

    // ------------------------------------------------------------------ agents that are not enabled, or not valid

    @Agent
    @Alternative
    @ApplicationScoped
    static class DisabledAgent {
        @Inject
        Trace trace;

        // Not valid either: no trigger. An agent that is not enabled is not checked
        @Action
        void act() {
            trace.add("disabled");
        }
    }

    @Test
    void anAgentThatIsNotEnabledIsLeftAlone() {
        BeanManager beanManager = start(DisabledAgent.class, BillingAgent.class).getBeanManager();

        fire(new Order("1"));

        assertThat(beanManager.getBeans(DisabledAgent.class)).isEmpty();
        assertThat(trace()).containsExactly("billing:1");
    }

    @Agent
    static class NoTriggerAgent {
        @Action
        void act() {}
    }

    @Agent
    static class MixedOrderAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action(order = 1)
        void first() {}

        @Action
        void unordered() {}
    }

    @Agent
    @Dependent
    static class DependentAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Test
    void anAgentWithoutTriggerIsADeploymentProblem() {
        assertThatThrownBy(() -> start(NoTriggerAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("Jakarta Agentic AI")
                .hasMessageContaining("NoTriggerAgent")
                .hasMessageContaining("no @Trigger");
    }

    @Test
    void whatMakesAnAgentInvalidIsReportedWhenTheApplicationStarts() {
        assertThatThrownBy(() -> start(MixedOrderAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("MixedOrderAgent");
        assertThatThrownBy(() -> start(DependentAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("@Dependent");
    }

    @Agent
    @ApplicationScoped
    static class MissingQualifiedBeanAgent {
        @Trigger
        void onOrder(@Observes Order order) {}

        @Action
        void act(@Urgent Trace noSuchBean, @Urgent Instance<Trace> lookedUpLater) {}
    }

    @Test
    void aQualifiedParameterThatNoBeanSatisfiesIsADeploymentProblem() {
        assertThatThrownBy(() -> start(MissingQualifiedBeanAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("parameter 1 of")
                .hasMessageContaining("MissingQualifiedBeanAgent.act")
                .hasMessageContaining("Urgent")
                .hasMessageNotContaining("parameter 2 of");
    }

    static class North {
        @Agent
        static class RouteAgent {
            @Trigger
            void onOrder(@Observes Order order) {}
        }
    }

    static class South {
        @Agent
        static class RouteAgent {
            @Trigger
            void onOrder(@Observes Order order) {}
        }
    }

    @Test
    void twoAgentsWithTheSameDefaultNameAreADefinitionError() {
        assertThatThrownBy(() -> start(North.RouteAgent.class, South.RouteAgent.class))
                .isInstanceOf(DefinitionException.class)
                .hasMessageContaining("Several beans are named \"routeAgent\"")
                .hasMessageContaining("North$RouteAgent")
                .hasMessageContaining("South$RouteAgent");
    }

    static class Preferred {
        @Agent
        @Alternative
        @Priority(1)
        static class RouteAgent {
            @Inject
            Trace trace;

            @Trigger
            void onParcel(@Observes Parcel parcel) {
                trace.add("preferred");
            }
        }
    }

    @Test
    void aSelectedAlternativeCanTakeTheNameOfAnotherAgent() {
        BeanManager beanManager =
                start(North.RouteAgent.class, Preferred.RouteAgent.class).getBeanManager();

        assertThat(beanManager.resolve(beanManager.getBeans("routeAgent")).getBeanClass())
                .isEqualTo(Preferred.RouteAgent.class);
    }

    @Named("routeAgent")
    @ApplicationScoped
    static class NotAnAgentButNamedLikeOne {}

    @Test
    void anAgentNameThatIsTheNameOfAnotherBeanIsADefinitionError() {
        assertThatThrownBy(() -> start(North.RouteAgent.class, NotAnAgentButNamedLikeOne.class))
                .isInstanceOf(DefinitionException.class)
                .hasMessageContaining("Several beans are named \"routeAgent\"")
                .hasMessageContaining("@Agent(name = ...)");
    }

    /** A class with a constructor without parameter: a bean, in an archive whose beans are all discovered. */
    public static class Crate {
        String label = "crate";
    }

    @Agent
    @ApplicationScoped
    static class CrateAgent {
        @Inject
        Trace trace;

        @Trigger
        void onCrate(Crate crate, LargeLanguageModel model) {
            trace.add("crate: " + crate.label);
        }
    }

    @Test
    void anEventWhoseClassIsAlsoABeanStillTriggersTheAgent() {
        start(CrateAgent.class, Crate.class);
        Crate crate = new Crate();
        crate.label = "the one that was fired";

        fire(crate);

        assertThat(trace()).containsExactly("crate: the one that was fired");
    }

    @Agent
    @ApplicationScoped
    static class QualifiedBeanAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {}

        @Action
        void act(@Urgent Labels labels) {
            trace.add("urgent labels");
        }
    }

    @Urgent
    @ApplicationScoped
    static class UrgentLabels extends Labels {}

    @Test
    void aQualifiedParameterThatABeanSatisfiesIsFine() {
        start(QualifiedBeanAgent.class, UrgentLabels.class);

        fire(new Order("1"));

        assertThat(trace()).containsExactly("urgent labels");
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

    @Test
    void aStereotypeWithAnotherScopeThanAgentNeedsTheScopeOnTheAgent() {
        // @Agent is a stereotype whose default scope is @WorkflowScoped: with another default scope there is none, and
        // the container refuses the bean
        assertThatThrownBy(() -> start(StereotypedAgent.class))
                .isInstanceOf(DefinitionException.class)
                .hasMessageContaining("StereotypedAgent");
    }

    // ------------------------------------------------------------------ the LargeLanguageModel bean

    static class ApplicationModel implements LargeLanguageModel {
        @Override
        public String query(String prompt) {
            return "application model: " + prompt;
        }

        @Override
        public <T> T query(String prompt, Class<T> resultType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T query(String prompt, Class<T> resultType, Object... parameters) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String query(String prompt, Object... parameters) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T unwrap(Class<T> implClass) {
            throw new UnsupportedOperationException();
        }
    }

    @ApplicationScoped
    static class ModelBean extends ApplicationModel {}

    @ApplicationScoped
    static class ModelProducer {
        @Produces
        @ApplicationScoped
        LargeLanguageModel model() {
            return new ApplicationModel();
        }
    }

    @Agent
    static class AskingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order, LargeLanguageModel model) {
            trace.add(model.query(order.id()));
        }
    }

    @Test
    void aLargeLanguageModelIsProvidedWhenTheApplicationHasNone() {
        BeanManager beanManager = start(BillingAgent.class).getBeanManager();

        Set<Bean<?>> models = beanManager.getBeans(LargeLanguageModel.class);

        assertThat(models).hasSize(1);
        Bean<?> model = models.iterator().next();
        assertThat(model.getBeanClass()).isEqualTo(LangChain4jLargeLanguageModel.class);
        assertThat(model.getScope()).isEqualTo(ApplicationScoped.class);
        assertThat(container.select(LargeLanguageModel.class).isResolvable()).isTrue();
    }

    @Test
    void theLargeLanguageModelBeanOfTheApplicationIsTheOneAgentsReceive() {
        start(ModelBean.class, AskingAgent.class);

        fire(new Order("hello"));

        assertThat(container.getBeanManager().getBeans(LargeLanguageModel.class))
                .hasSize(1);
        assertThat(trace()).containsExactly("application model: hello");
    }

    @Test
    void aProducedLargeLanguageModelIsRespectedToo() {
        start(ModelProducer.class, AskingAgent.class);

        fire(new Order("hello"));

        assertThat(container.getBeanManager().getBeans(LargeLanguageModel.class))
                .hasSize(1);
        assertThat(trace()).containsExactly("application model: hello");
    }

    @Urgent
    @ApplicationScoped
    static class UrgentModel extends ModelBean {}

    @Test
    void aModelThatOnlyHasAQualifierOfItsOwnLeavesTheDefaultOneInPlace() {
        BeanManager beanManager = start(UrgentModel.class, BillingAgent.class).getBeanManager();

        Set<Bean<?>> defaults = beanManager.getBeans(LargeLanguageModel.class);

        assertThat(defaults).hasSize(1);
        assertThat(defaults.iterator().next().getBeanClass()).isEqualTo(LangChain4jLargeLanguageModel.class);
    }

    @Alternative
    @Priority(1)
    @ApplicationScoped
    static class PreferredModel extends ModelBean {}

    /** Registers a model the way another extension does: too late for ours to know. */
    static class OtherModelExtension implements Extension {
        void afterBeanDiscovery(@Observes AfterBeanDiscovery event) {
            event.<LargeLanguageModel>addBean()
                    .types(LargeLanguageModel.class, Object.class)
                    .scope(ApplicationScoped.class)
                    .alternative(true)
                    .priority(1)
                    .createWith(context -> new ModelBean());
        }
    }

    @Test
    void anAlternativeModelWinsOverTheDefaultOneWhereverItComesFrom() {
        container = new Weld()
                .disableDiscovery()
                .addExtension(new AgenticAiPortableExtension())
                .addExtension(new OtherModelExtension())
                .addBeanClasses(Trace.class, AskingAgent.class)
                .initialize();

        fire(new Order("hello"));

        assertThat(trace()).containsExactly("application model: hello");
    }

    @Test
    void anAgentIsFoundByItsName() {
        start(BillingAgent.class);

        assertThat(container.select(Object.class, NamedLiteral.of("billing")).isResolvable())
                .isTrue();
    }
}
