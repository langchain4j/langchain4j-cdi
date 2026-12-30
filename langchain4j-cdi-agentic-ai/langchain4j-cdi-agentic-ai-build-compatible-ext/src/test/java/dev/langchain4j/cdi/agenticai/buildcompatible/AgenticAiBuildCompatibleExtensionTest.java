package dev.langchain4j.cdi.agenticai.buildcompatible;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.LlmSettings;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Result;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.ObserverException;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.inject.Specializes;
import jakarta.enterprise.inject.Stereotype;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.DefinitionException;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.enterprise.inject.spi.ProcessManagedBean;
import jakarta.enterprise.util.AnnotationLiteral;
import jakarta.enterprise.util.TypeLiteral;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Qualifier;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The build-compatible extension, on Weld: Weld runs build-compatible extensions through a portable extension of its
 * own, which is how Helidon runs them.
 */
class AgenticAiBuildCompatibleExtensionTest {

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

    /** Answers with the prompt; with the earlier prompts of the conversation for {@code [history]}. */
    @ApplicationScoped
    static class EchoModel implements ChatModel {
        @Override
        public ChatResponse doChat(ChatRequest request) {
            List<String> prompts = request.messages().stream()
                    .filter(UserMessage.class::isInstance)
                    .map(message -> ((UserMessage) message).singleText())
                    .toList();
            String last = prompts.get(prompts.size() - 1);
            String answer = last.contains("[history]")
                    ? prompts.subList(0, prompts.size() - 1).stream().collect(Collectors.joining(" | "))
                    : "echo: " + last;
            return ChatResponse.builder().aiMessage(AiMessage.from(answer)).build();
        }
    }

    public record Order(String item, int quantity) {}

    public record Quote(String item, int total) {}

    record Broken(String text) {}

    record Question(String text) {}

    /** No scope, no name: the extension gives both. */
    @Agent
    static class PricingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {
            trace.add("trigger " + order.item());
        }

        @Decision
        Result inStock(Order order) {
            return new Result(order.quantity() <= 100, "stock checked");
        }

        @Action
        Quote price(Order order) {
            trace.add("price");
            return new Quote(order.item(), order.quantity() * 3);
        }

        @Outcome
        void done(Quote quote) {
            trace.add("outcome " + quote.total());
        }

        @PreDestroy
        void destroyed() {
            trace.add("destroyed");
        }
    }

    @Agent(name = "failing")
    @ApplicationScoped
    static class FailingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onBroken(@Observes Broken broken) {}

        @Action
        void fail(Broken broken) {
            if (broken.text().equals("state")) {
                throw new IllegalStateException("handled");
            }
            throw new IllegalArgumentException("not handled: " + broken.text());
        }

        @OnException
        void recover(IllegalStateException e) {
            trace.add("recovered from " + e.getMessage());
        }
    }

    @Agent
    @LlmSettings(systemMessage = "You are brief.")
    static class AskingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onQuestion(@Observes Question question, LargeLanguageModel llm) {
            trace.add(llm.query("Q: {}", question.text()));
        }

        @Outcome
        void done(LargeLanguageModel llm) {
            trace.add("history: " + llm.query("[history]"));
        }
    }

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @interface Urgent {}

    @Agent
    static class UrgentAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes @Urgent Order order) {
            trace.add("urgent " + order.item());
        }
    }

    private WeldContainer container;

    private void start(Class<?>... beanClasses) {
        container = new Weld()
                .disableDiscovery()
                .addBeanClasses(Trace.class)
                .addBeanClasses(beanClasses)
                .initialize();
    }

    @AfterEach
    void stop() {
        if (container != null) {
            container.close();
        }
    }

    private List<String> trace() {
        return container.select(Trace.class).get().entries();
    }

    private void fire(Object event) {
        container.getBeanManager().getEvent().fire(event);
    }

    @Test
    void anEventRunsTheWorkflowOfTheAgent() {
        start(PricingAgent.class);

        fire(new Order("pens", 4));

        assertThat(trace()).containsExactly("trigger pens", "price", "outcome 12", "destroyed");
    }

    @Test
    void theTriggerIsNotAlsoAnObserverOfTheContainer() {
        start(PricingAgent.class);

        fire(new Order("pens", 500));

        // Once, by the workflow, which the decision then stopped
        assertThat(trace()).containsExactly("trigger pens", "destroyed");
    }

    @Test
    void anAgentIsWorkflowScopedAndNamedByDefault() {
        start(PricingAgent.class, FailingAgent.class);
        BeanManager beanManager = container.getBeanManager();

        Bean<?> pricing = beanManager.resolve(beanManager.getBeans("pricingAgent"));
        Bean<?> failing = beanManager.resolve(beanManager.getBeans("failing"));

        assertThat(pricing.getBeanClass()).isEqualTo(PricingAgent.class);
        assertThat(pricing.getScope()).isEqualTo(WorkflowScoped.class);
        assertThat(failing.getScope()).isEqualTo(ApplicationScoped.class);
    }

    /** Keeps the annotations of the bean classes as the extensions left them, without what stereotypes give. */
    static class BeanClassAnnotations implements Extension {
        private final Map<Class<?>, Set<Class<? extends Annotation>>> declared = new HashMap<>();

        void record(@Observes ProcessManagedBean<?> event) {
            declared.put(
                    event.getAnnotatedBeanClass().getJavaClass(),
                    event.getAnnotatedBeanClass().getAnnotations().stream()
                            .map(Annotation::annotationType)
                            .collect(Collectors.toSet()));
        }
    }

    @Test
    void anAgentWithoutScopeIsGivenOneOfItsOwn() {
        // Weld takes the scope from the stereotype @Agent, so the scope of the bean does not tell. Quarkus does not
        // know the stereotype when the API is not in its index: without a scope on its class the agent is not a bean
        BeanClassAnnotations annotations = new BeanClassAnnotations();
        container = new Weld()
                .disableDiscovery()
                .addExtension(annotations)
                .addBeanClasses(Trace.class, PricingAgent.class, FailingAgent.class)
                .initialize();

        assertThat(annotations.declared.get(PricingAgent.class)).contains(WorkflowScoped.class);
        // The scope an agent declares is the only one it has
        assertThat(annotations.declared.get(FailingAgent.class))
                .contains(ApplicationScoped.class)
                .doesNotContain(WorkflowScoped.class);
    }

    @Test
    void anUnhandledFailureReachesTheCodeThatFiredTheEventAsAnObserverException() {
        start(FailingAgent.class);

        assertThatThrownBy(() -> fire(new Broken("argument")))
                .isInstanceOf(ObserverException.class)
                .cause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("not handled: argument");
        // A handled one does not
        fire(new Broken("state"));
        assertThat(trace()).containsExactly("recovered from handled");
    }

    @Test
    void aQualifiedTriggerOnlySeesItsEvents() {
        start(UrgentAgent.class);

        fire(new Order("pens", 1));
        container
                .getBeanManager()
                .getEvent()
                .select(new Urgent() {
                    @Override
                    public Class<Urgent> annotationType() {
                        return Urgent.class;
                    }

                    @Override
                    public boolean equals(Object other) {
                        return other instanceof Urgent;
                    }

                    @Override
                    public int hashCode() {
                        return 0;
                    }
                })
                .fire(new Order("ink", 1));

        assertThat(trace()).containsExactly("urgent ink");
    }

    @Test
    void theLargeLanguageModelIsBackedByTheChatModelWithTheSettingsOfTheAgent() {
        start(AskingAgent.class, EchoModel.class);

        fire(new Question("why?"));

        assertThat(trace()).containsExactly("echo: Q: why?", "history: Q: why?");
    }

    @ApplicationScoped
    static class OwnModel implements LargeLanguageModel {
        @Override
        public String query(String prompt) {
            return "own: " + prompt;
        }

        @Override
        public <T> T query(String prompt, Class<T> resultType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String query(String prompt, Object... parameters) {
            return "own: " + prompt;
        }

        @Override
        public <T> T query(String prompt, Class<T> resultType, Object... parameters) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T unwrap(Class<T> implClass) {
            return implClass.cast(this);
        }
    }

    @Test
    void theModelOfTheApplicationTakesThePlaceOfOurs() {
        start(AskingAgent.class, OwnModel.class);

        fire(new Question("why?"));

        assertThat(trace()).containsExactly("own: Q: {}", "history: own: [history]");
        // It is only looked up: it has a name, for the containers that remove the beans nothing injects
        assertThat(container.getBeanManager().getBeans("quarkus-protected-" + OwnModel.class.getName()))
                .hasSize(1);
    }

    @Test
    void anApplicationRunsAnAgentAndReadsWhatItProduced() {
        start(PricingAgent.class, FailingAgent.class);
        AgentRunner agents = container.select(AgentRunner.class).get();

        WorkflowState state = agents.run(PricingAgent.class, new Order("pens", 4));

        assertThat(state.completed()).isTrue();
        assertThat(state.lastResult(Quote.class)).contains(new Quote("pens", 12));
        assertThatThrownBy(() -> agents.run(FailingAgent.class, new Broken("argument")))
                .isInstanceOf(WorkflowFailedException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    /** Observes lists of numbers, and of nothing else. */
    @Agent
    static class NumbersAgent {
        @Inject
        Trace trace;

        @Trigger
        void onNumbers(@Observes List<? extends Number> numbers) {
            trace.add("numbers " + numbers);
        }
    }

    @Test
    void aTriggerObservesItsParameterizedEventTypeAndNoOther() {
        start(NumbersAgent.class);

        container
                .getBeanManager()
                .getEvent()
                .select(new TypeLiteral<List<String>>() {})
                .fire(List.of("text"));
        container
                .getBeanManager()
                .getEvent()
                .select(new TypeLiteral<List<Integer>>() {})
                .fire(List.of(1, 2));

        assertThat(trace()).containsExactly("numbers [1, 2]");
    }

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @interface Region {
        String value();
    }

    static final class RegionLiteral extends AnnotationLiteral<Region> implements Region {
        private final String value;

        RegionLiteral(String value) {
            this.value = value;
        }

        @Override
        public String value() {
            return value;
        }
    }

    @Agent
    static class EuropeAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes @Region("eu") Order order) {
            trace.add("eu " + order.item());
        }
    }

    @Test
    void theMembersOfTheQualifiersOfATriggerCount() {
        start(EuropeAgent.class);

        container.getBeanManager().getEvent().select(new RegionLiteral("us")).fire(new Order("pens", 1));
        container.getBeanManager().getEvent().select(new RegionLiteral("eu")).fire(new Order("ink", 1));

        assertThat(trace()).containsExactly("eu ink");
    }

    @Agent
    static class LaterAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@ObservesAsync Order order) {
            trace.add("later " + order.item());
        }

        @Action
        void fail(Order order) {
            if (order.quantity() == 0) {
                throw new IllegalArgumentException("nothing ordered");
            }
        }
    }

    @Test
    void anAsynchronousTriggerRunsTheWorkflowForAsynchronousEvents() throws Exception {
        start(LaterAgent.class);

        fire(new Order("pens", 1));
        assertThat(trace()).isEmpty();

        container
                .getBeanManager()
                .getEvent()
                .fireAsync(new Order("ink", 1))
                .toCompletableFuture()
                .get(10, TimeUnit.SECONDS);
        assertThat(trace()).containsExactly("later ink");

        // The failure of the workflow is the failure of the observer
        assertThatThrownBy(() -> container
                        .getBeanManager()
                        .getEvent()
                        .fireAsync(new Order("ink", 0))
                        .toCompletableFuture()
                        .get(10, TimeUnit.SECONDS))
                .hasStackTraceContaining("nothing ordered");
    }

    @Stereotype
    @ApplicationScoped
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @interface Shared {}

    @Agent
    @Shared
    static class SharedAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Test
    void aStereotypeWithAnotherScopeThanAgentNeedsTheScopeOnTheAgent() {
        // @Agent is a stereotype whose default scope is @WorkflowScoped: with another default scope there is none, and
        // the container refuses the bean
        assertThatThrownBy(() -> start(SharedAgent.class))
                .isInstanceOf(DefinitionException.class)
                .hasMessageContaining("SharedAgent");
    }

    /** Not an agent: its trigger is the trigger of the agents that extend it. */
    abstract static class OrderHandling {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {
            trace.add("inherited trigger " + order.item());
        }
    }

    @Agent
    static class HandlingAgent extends OrderHandling {
        @Action
        void handle(Order order) {
            trace.add("handled " + order.item());
        }
    }

    @Test
    void anInheritedTriggerRunsTheWorkflowOnce() {
        start(HandlingAgent.class);

        fire(new Order("pens", 1));

        assertThat(trace()).containsExactly("inherited trigger pens", "handled pens");
    }

    @Agent
    @ApplicationScoped
    @Named("desk")
    static class DeskAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {
            trace.add(who() + " " + order.item());
        }

        String who() {
            return "desk";
        }
    }

    @Agent
    @Specializes
    @ApplicationScoped
    static class NightDeskAgent extends DeskAgent {
        @Override
        @Trigger
        void onOrder(@Observes Order order) {
            super.onOrder(order);
        }

        @Override
        String who() {
            return "night desk";
        }
    }

    @Test
    void anAgentThatSpecializesAnotherTakesItsPlaceAndItsName() {
        start(DeskAgent.class, NightDeskAgent.class);
        BeanManager beanManager = container.getBeanManager();

        fire(new Order("pens", 1));

        assertThat(trace()).containsExactly("night desk pens");
        assertThat(beanManager.resolve(beanManager.getBeans("desk")).getBeanClass())
                .isEqualTo(NightDeskAgent.class);
    }

    @Agent(name = "twin")
    static class FirstTwinAgent {
        @Trigger
        void onOrder(@Observes Order order) {}
    }

    @Agent(name = "twin")
    static class SecondTwinAgent {
        @Trigger
        void onBroken(@Observes Broken broken) {}
    }

    @Test
    void twoAgentsWithOneNameFailTheDeployment() {
        assertThatThrownBy(() -> start(FirstTwinAgent.class, SecondTwinAgent.class))
                .hasMessageContaining("twin");
    }

    /** Gives a scope and a name, as {@code jakarta.enterprise.inject.Model} does. */
    @Stereotype
    @ApplicationScoped
    @Named
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @interface Component {}

    @Component
    static class Warehouse {
        String label() {
            return "warehouse";
        }
    }

    @Agent
    static class StockAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order, Warehouse warehouse) {
            trace.add(warehouse.label() + " " + order.item());
        }
    }

    @Test
    void aBeanAPhaseTakesKeepsTheNameItsStereotypeGivesIt() {
        start(StockAgent.class, Warehouse.class);

        fire(new Order("pens", 1));

        assertThat(trace()).containsExactly("warehouse pens");
        assertThat(container.getBeanManager().getBeans("warehouse")).hasSize(1);
        assertThat(container.getBeanManager().getBeans("quarkus-protected-" + Warehouse.class.getName()))
                .isEmpty();
    }

    @Agent
    static class NoTriggerAgent {
        @Action
        void act() {}
    }

    @Test
    void anAgentThatIsNotValidFailsTheDeployment() {
        assertThatThrownBy(() -> start(NoTriggerAgent.class))
                .hasMessageContaining("Jakarta Agentic AI")
                .hasMessageContaining("has no @Trigger method");
    }
}
