package dev.langchain4j.cdi.agenticai.portableextension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.UntypedAgent;
import dev.langchain4j.agentic.internal.AgentExecutor;
import dev.langchain4j.cdi.agent.CommonAgentCreator;
import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.SubAgent;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import dev.langchain4j.cdi.core.portableextension.LangChain4JAIServicePortableExtension;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Result;
import jakarta.ai.agent.Trigger;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.inject.Inject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Agents of Jakarta Agentic AI as the sub-agents of LangChain4j topologies. */
class AgenticAiSubAgentTest {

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

    public record Order(String item, int quantity) {}

    public record Quote(String item, int total) {}

    /** Told where its event is and where its result goes. A workflow scoped agent: one instance for each run. */
    @Agent(description = "Prices an order")
    @SubAgent(inputKey = "order", outputKey = "quote", outputType = Quote.class)
    public static class PricingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOrder(@Observes Order order) {
            trace.add("pricing " + order.item());
        }

        @Decision
        Result inStock(Order order) {
            return new Result(order.quantity() <= 100, "stock checked");
        }

        @Action
        Quote price(Order order) {
            return new Quote(order.item(), order.quantity() * 3);
        }

        @Action
        String note(Quote quote) {
            return "a note that is not the result";
        }

        @PreDestroy
        void done() {
            trace.add("pricing done");
        }
    }

    /** Without {@code @SubAgent}: the event is read under {@code quote}, the result written under the agent's name. */
    @Agent(name = "packer", description = "Packs what was quoted")
    @ApplicationScoped
    public static class PackingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onQuote(Quote quote) {
            trace.add("packing " + quote.item());
        }

        @Action
        String pack(Quote quote) throws IOException {
            if (quote.total() == 0) {
                throw new IllegalStateException("nothing to pack");
            }
            if (quote.total() < 0) {
                throw new IOException("the scale is broken");
            }
            return "packed " + quote.item() + " worth " + quote.total();
        }
    }

    @RegisterSequenceAgent(
            subAgentNames = {"pricingAgent", "packer"},
            outputKey = "packer")
    public interface OrderPipeline {
        String handle(@V("order") Order order);
    }

    /** Text in, text out, by type: a loop runs it several times, and the scope then holds its own earlier output. */
    @Agent(name = "polisher")
    @SubAgent(outputKey = "polished")
    @ApplicationScoped
    public static class PolishingAgent {
        @Trigger
        void onDraft(String draft) {}

        @Decision
        Result worthPolishing(String draft) {
            return new Result(!draft.isBlank(), "checked for text");
        }

        @Action
        String polish(String draft) {
            return draft.strip() + "!";
        }
    }

    public record Rush(Order order) {}

    /** The other way round: a phase is given an agent that langchain4j-cdi registered, as any other bean. */
    @Agent
    @ApplicationScoped
    public static class DispatchAgent {
        @Inject
        Trace trace;

        @Trigger
        void onRush(@Observes Rush rush) {}

        @Action
        String dispatch(Rush rush, OrderPipeline pipeline) {
            return pipeline.handle(rush.order());
        }

        @Outcome
        void done(String packed) {
            trace.add("dispatched: " + packed);
        }
    }

    private WeldContainer container;

    @BeforeEach
    void start() {
        container = new Weld()
                .disableDiscovery()
                .addExtension(new AgenticAiPortableExtension())
                .addExtension(new LangChain4JAIServicePortableExtension())
                .addBeanClasses(
                        Trace.class,
                        PricingAgent.class,
                        PackingAgent.class,
                        OrderPipeline.class,
                        DispatchAgent.class,
                        PolishingAgent.class)
                .initialize();
    }

    @AfterEach
    void stop() {
        container.close();
    }

    private List<String> trace() {
        return container.select(Trace.class).get().entries();
    }

    @Test
    void jakartaAgentsRunAsTheStepsOfASequenceAgent() {
        OrderPipeline pipeline = container.select(OrderPipeline.class).get();

        assertThat(pipeline.handle(new Order("pens", 4))).isEqualTo("packed pens worth 12");
        // Each workflow ran to its end, with its own workflow scoped instances, before the next step
        assertThat(trace()).containsExactly("pricing pens", "pricing done", "packing pens");
    }

    @Test
    void aPhaseCanCallATopologyThatRunsOtherJakartaAgents() {
        container.getBeanManager().getEvent().fire(new Rush(new Order("ink", 2)));

        // The workflows of the sub-agents run inside the action of the dispatching workflow, each on its own
        assertThat(trace())
                .containsExactly("pricing ink", "pricing done", "packing ink", "dispatched: packed ink worth 6");
    }

    @Test
    void anAgentIsDescribedToLangChain4jByItsAgentAnnotation() {
        Object pricing =
                container.select(Object.class, NamedLiteral.of("pricingAgent")).get();
        Object packing =
                container.select(Object.class, NamedLiteral.of("packer")).get();

        AgentExecutor pricingExecutor = (AgentExecutor) CommonAgentCreator.toAgentExecutor(pricing);
        AgentExecutor packingExecutor = (AgentExecutor) CommonAgentCreator.toAgentExecutor(packing);

        assertThat(pricingExecutor.agentInvoker().name()).isEqualTo("pricingAgent");
        assertThat(pricingExecutor.agentInvoker().description()).isEqualTo("Prices an order");
        assertThat(pricingExecutor.agentInvoker().outputKey()).isEqualTo("quote");
        assertThat(packingExecutor.agentInvoker().name()).isEqualTo("packer");
        assertThat(packingExecutor.agentInvoker().outputKey()).isEqualTo("packer");
    }

    private Object subAgent(String beanName) {
        return CommonAgentCreator.toAgentExecutor(
                container.select(Object.class, NamedLiteral.of(beanName)).get());
    }

    private static Stream<Throwable> causes(Throwable thrown) {
        return Stream.iterate(thrown, cause -> cause != null, Throwable::getCause);
    }

    @Test
    void aWorkflowThatADecisionStopsHasNoResult() {
        UntypedAgent pricingOnly = AgenticServices.sequenceBuilder()
                .subAgents(subAgent("pricingAgent"))
                .outputKey("quote")
                .build();

        assertThat(pricingOnly.invoke(Map.of("order", new Order("pens", 4)))).isEqualTo(new Quote("pens", 12));
        // Out of stock: the decision stops the workflow before a quote is made
        assertThat(pricingOnly.invoke(Map.of("order", new Order("pens", 500)))).isNull();
        // A quote that was there is not taken for the result of this run
        assertThat(pricingOnly.invoke(Map.of("order", new Order("pens", 500), "quote", new Quote("ink", 1))))
                .isNull();
    }

    @Test
    void whatAStoppingDecisionReturnsIsNotTheResult() {
        UntypedAgent once = AgenticServices.sequenceBuilder()
                .subAgents(subAgent("polisher"))
                .outputKey("polished")
                .build();

        // The decision returns a Result with details in both cases: only the completed workflow has a result
        assertThat(once.invoke(Map.of("draft", " hello "))).isEqualTo("hello!");
        assertThat(once.invoke(Map.of("draft", "  "))).isNull();
    }

    @Test
    void theEventFoundByItsTypeIsNotWhatTheAgentWroteItself() {
        // The second iteration finds the draft and the polished text of the first: only the draft is its event
        UntypedAgent twice = AgenticServices.loopBuilder()
                .subAgents(subAgent("polisher"))
                .maxIterations(2)
                .outputKey("polished")
                .build();

        assertThat(twice.invoke(Map.of("draft", " hello "))).isEqualTo("hello!");
    }

    @Test
    void theEventIsReadUnderTheNameOfItsTypeBeforeItIsLookedForByType() {
        UntypedAgent packingOnly = AgenticServices.sequenceBuilder()
                .subAgents(subAgent("packer"))
                .outputKey("packer")
                .build();

        // Two quotes: the one under "quote" is the event
        assertThat(packingOnly.invoke(Map.of("quote", new Quote("pens", 12), "other", new Quote("ink", 5))))
                .isEqualTo("packed pens worth 12");
        // What a model would produce for the declared argument is converted to the event type
        assertThat(packingOnly.invoke(Map.of("quote", Map.of("item", "ink", "total", 5))))
                .isEqualTo("packed ink worth 5");
    }

    @Test
    void anEventThatCannotBeFoundInTheScopeFailsTheAgent() {
        UntypedAgent packingOnly = AgenticServices.sequenceBuilder()
                .subAgents(subAgent("packer"))
                .outputKey("packer")
                .build();

        assertThatThrownBy(() -> packingOnly.invoke(Map.of("order", new Order("pens", 4))))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("is triggered by a " + Quote.class.getName())
                .hasMessageContaining("no \"quote\"")
                .hasMessageContaining("holds no value of that type")
                .hasMessageContaining("@SubAgent(inputKey = ...)");
        assertThatThrownBy(
                        () -> packingOnly.invoke(Map.of("first", new Quote("pens", 12), "second", new Quote("ink", 5))))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("holds several values of that type");
        // The same quote under two keys is one event
        assertThat(packingOnly.invoke(Map.of("first", new Quote("pens", 12), "second", new Quote("pens", 12))))
                .isEqualTo("packed pens worth 12");
        // A value of another type under the key of the event is not passed over for the quote found elsewhere
        assertThatThrownBy(() -> packingOnly.invoke(Map.of("quote", 42, "other", new Quote("pens", 12))))
                .satisfies(thrown ->
                        assertThat(causes(thrown).map(Throwable::toString)).anyMatch(text -> text.contains("quote")));
    }

    @Test
    void aWorkflowThatFailsFailsTheTopologyWithTheExceptionOfThePhase() {
        UntypedAgent packingOnly = AgenticServices.sequenceBuilder()
                .subAgents(subAgent("packer"))
                .outputKey("packer")
                .build();

        assertThatThrownBy(() -> packingOnly.invoke(Map.of("quote", new Quote("air", 0))))
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .hasRootCauseMessage("nothing to pack")
                // Not wrapped in the exception of the engine: the topology knows which agent failed
                .satisfies(thrown -> assertThat(causes(thrown)).noneMatch(WorkflowFailedException.class::isInstance));
    }

    @Test
    void aCheckedExceptionOfAPhaseIsAmongTheCausesToo() {
        UntypedAgent packingOnly = AgenticServices.sequenceBuilder()
                .subAgents(subAgent("packer"))
                .outputKey("packer")
                .build();

        assertThatThrownBy(() -> packingOnly.invoke(Map.of("quote", new Quote("air", -1))))
                .hasRootCauseInstanceOf(IOException.class)
                .hasRootCauseMessage("the scale is broken");
    }

    @Agent
    static class UnknownAgent {
        @Trigger
        void onOrder(Order order) {}
    }

    @Test
    void anAgentClassThatIsNotABeanCannotBeASubAgent() {
        assertThatThrownBy(() -> CommonAgentCreator.toAgentExecutor(new UnknownAgent()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(UnknownAgent.class.getName())
                .hasMessageContaining("not an agent of this CDI container");
    }

    // ------------------------------------------------------------------ AgentRunner

    @Test
    void anApplicationRunsAnAgentAndReadsWhatItProduced() {
        AgentRunner agents = container.select(AgentRunner.class).get();

        WorkflowState priced = agents.run(PricingAgent.class, new Order("pens", 4));
        assertThat(priced.status()).isEqualTo(WorkflowState.Status.COMPLETED);
        assertThat(priced.lastResult(Quote.class)).contains(new Quote("pens", 12));
        assertThat(priced.lastResult()).contains("a note that is not the result");

        WorkflowState outOfStock = agents.run(PricingAgent.class, new Order("pens", 500));
        assertThat(outOfStock.status()).isEqualTo(WorkflowState.Status.STOPPED);
        assertThat(outOfStock.completed()).isFalse();
        assertThat(outOfStock.lastResult(Quote.class)).isEmpty();
        // No CDI event: the workflows ran, each with its own instance of the workflow scoped agent
        assertThat(trace()).containsExactly("pricing pens", "pricing done", "pricing pens", "pricing done");
    }

    @Test
    void aWorkflowRunByTheApplicationFailsWithAWorkflowFailedException() {
        AgentRunner agents = container.select(AgentRunner.class).get();

        assertThatThrownBy(() -> agents.run(PackingAgent.class, new Quote("air", 0)))
                .isInstanceOfSatisfying(WorkflowFailedException.class, failed -> {
                    assertThat(failed.agentName()).isEqualTo("packer");
                    assertThat(failed.getCause())
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessage("nothing to pack");
                    assertThat(failed.state()).map(WorkflowState::status).contains(WorkflowState.Status.FAILED);
                });
        assertThatThrownBy(() -> agents.run(UnknownAgent.class, new Order("pens", 4)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("is not an agent");
        assertThatThrownBy(() -> agents.run(Trace.class, new Order("pens", 4)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
