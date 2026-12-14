---
title: Agent Orchestration
description: Wire multi-agent topologies using CDI annotations -- sequence, loop, parallel, supervisor, and more.
layout: page
---

# Agent Orchestration

LangChain4j CDI provides 12 per-topology stereotype annotations for wiring agents. Each annotation declares an agent with topology-specific behavior and shares a common set of attributes.

## Available Topologies

| Annotation | Description |
|-----------|-------------|
| `@RegisterSimpleAgent` | Single agent execution |
| `@RegisterSequenceAgent` | Sequential pipeline of sub-agents |
| `@RegisterLoopAgent` | Iterative agent execution with a condition |
| `@RegisterParallelAgent` | Concurrent execution of sub-agents |
| `@RegisterParallelMapperAgent` | Map input to parallel sub-agents |
| `@RegisterConditionalAgent` | Conditional routing to sub-agents |
| `@RegisterSupervisorAgent` | Supervisor-managed delegation |
| `@RegisterPlannerAgent` | Plan-and-execute orchestration |
| `@RegisterA2AAgent` | Agent-to-Agent protocol integration |
| `@RegisterMcpClientAgent` | MCP client consuming external servers |
| `@RegisterHumanInTheLoopAgent` | Human approval in agent flow |
| `@RegisterDecisionAgent` | Decision agent execution |
| `@RegisterRegistryAgent` | Agent taken already built from the LangChain4j `AgentsRegistry` |

## Common Attributes

All 11 topologies share these attributes:

| Attribute | Type | Default | Description |
|-----------|------|---------|-------------|
| `scope` | `Class<? extends Annotation>` | `ApplicationScoped.class` | CDI scope |
| `name` | `String` | `""` | Agent name |
| `description` | `String` | `""` | Agent description |
| `outputKey` | `String` | `""` | Key for storing output in `AgenticScope` |
| `typedOutputKey` | `Class<? extends TypedKey<?>>` | `Agent.NoTypedKey.class` | Type-safe output key |
| `optional` | `boolean` | `false` | Skip silently when arguments are missing |
| `summarizedContext` | `String[]` | `{}` | Agent names whose context to summarize and inject into the prompt. Used only by a Simple agent with an `@Agent` method; deprecated on the other topologies, where it is ignored with a warning |
| `agentListenerName` | `String` | `""` | CDI bean name of an `AgentListener` |

## Hook Attributes

Some topologies support callback hooks resolved as CDI beans by name:

| Attribute | Bean Type | Available On |
|-----------|-----------|------------|
| `errorHandlerName` | `Function<ErrorContext, ErrorRecoveryResult>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `outputProviderName` | `Function<AgenticScope, Object>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `beforeCallName` | `Consumer<AgenticScope>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |

## Non-AI Agents

A non-AI agent is a step of an agentic system written in plain Java, with no model call. It needs no stereotype: any
named CDI bean with a method annotated with LangChain4j's `@Agent` can be listed in `subAgentNames`. The method
runs on the bean, so it can use injected fields, and its parameters are read from the `AgenticScope` with `@V`.

```java
@ApplicationScoped
@Named("priceCalculator")
public class PriceCalculator {

    @Inject
    TaxService taxes;

    @Agent(description = "Computes the total price", outputKey = "total")
    public double total(@V("amount") double amount) {
        return amount + taxes.taxFor(amount);
    }

    @ActivationCondition
    public boolean hasAmount(@V("amount") double amount) {
        return amount > 0;
    }
}

@RegisterSequenceAgent(subAgentNames = {"orderParser", "priceCalculator"}, outputKey = "total")
public interface OrderAgent {
    double process(@V("order") String order);
}
```

The name, description, output key, `async` and `optional` settings come from `@Agent`. The bean is its own helper
object: it can declare `@ActivationCondition` and `@AgentListenerSupplier` instance methods, which cannot be
`private` or `final`.

## Registry Agents

`@RegisterRegistryAgent` exposes as a CDI bean an agent taken already built from the LangChain4j `AgentsRegistry`,
whose providers are discovered through `ServiceLoader`. `registryName` is the name of the agent in the registry and
`name` the CDI bean name used in `subAgentNames`.

```java
@RegisterRegistryAgent(name = "translator", registryName = "shared-translator")
public interface TranslatorAgent {}

@RegisterSequenceAgent(subAgentNames = {"writer", "translator"}, outputKey = "translation")
public interface PublishingAgent {
    String publish(@V("topic") String topic);
}
```

The name, description, output key and the other settings are the ones of the agent in the registry, so the
annotation has no such attributes. Creation fails when the registry has no agent of that name. The bean is meant to
be used as a sub-agent: calling a method of the interface directly works only if the registered agent implements
that interface.

## Activation Conditions

An activation condition decides whether an agent runs when it is invoked as a sub-agent; when it is false the agent
is skipped. `activationConditionName` names a `Predicate<AgenticScope>` bean and `activationConditionDescription`
describes it for logs and reports. Both are available on every topology except Registry, whose agent comes already
built. An `@ActivationCondition` method on a [helper bean](#helper-beans) does the same; when both are set,
`activationConditionName` takes precedence.

```java
@RegisterHumanInTheLoopAgent(
    outputKey = "approval",
    activationConditionName = "needsApproval",
    activationConditionDescription = "the amount is large"
)
public interface ApprovalAgent {
    static String askUser(AgenticScope scope) { ... }
}
```

## Simple Agent Tool Options

`@RegisterSimpleAgent` also controls how its tools are called, with or without an `@Agent` method, with the same
attributes as `@RegisterAIService`:

| Attribute | Description |
|-----------|-------------|
| `maxToolCallingRoundTrips` | Maximum number of LLM responses with tool calls in one invocation; `-1` keeps the LangChain4j default (100), any other value must be positive |
| `executeToolsConcurrently` | Executes the tool calls of one LLM response concurrently, on the default executor of LangChain4j |
| `toolExecutorName` | CDI bean name of the `Executor` that runs the tool calls; setting it also enables concurrent execution |

When `toolExecutorName` names a bean that cannot be resolved, a warning is logged and `executeToolsConcurrently`
applies as declared.

It also takes these CDI bean names, which `@RegisterAIService` takes too, except `contextName`:

| Attribute | Bean Type | Description |
|-----------|-----------|-------------|
| `toolProviderNames` | `ToolProvider` | More tool providers, added to the one named by `toolProviderName` |
| `toolSearchStrategyName` | `ToolSearchStrategy` | Lets the LLM discover the tools it needs instead of receiving them all upfront |
| `hallucinatedToolNameStrategyName` | `Function<ToolExecutionRequest, ToolExecutionResultMessage>` | Answers the LLM when it asks for a tool that does not exist |
| `inputGuardrailsConfigName` | `InputGuardrailsConfig` | Configuration of the input guardrails |
| `outputGuardrailsConfigName` | `OutputGuardrailsConfig` | Configuration of the output guardrails, such as the maximum number of retries |
| `toolInputGuardrailNames` | `ToolInputGuardrail` | Guardrails of the arguments of every tool call; `toolInputGuardrails` lists them by class instead |
| `toolOutputGuardrailNames` | `ToolOutputGuardrail` | Guardrails of the result of every tool call; `toolOutputGuardrails` lists them by class instead |
| `toolInputGuardrailsConfigName` | `ToolInputGuardrailsConfig` | Configuration of the tool input guardrails |
| `toolOutputGuardrailsConfigName` | `ToolOutputGuardrailsConfig` | Configuration of the tool output guardrails |
| `systemMessageTransformerName` | `UnaryOperator<String>` or `BiFunction<String, InvocationContext, String>` | Transforms the system message before each call to the LLM |
| `contextName` | `Function<AgenticScope, String>` | Adds context from the agentic scope to the prompt when the agent runs in an agentic system. Needs an `@Agent` method |

## A2A Agent Options

`@RegisterA2AAgent` (module `langchain4j-cdi-a2a`) also takes:

| Attribute | Description |
|-----------|-------------|
| `tenant` | Tenant of the remote A2A server |
| `resolutionTimeoutSeconds` | Timeout to resolve the agent card; `-1` keeps the framework default |
| `clientCustomizerName` | CDI bean name of a `Consumer` of the A2A client builder |
| `agentCardHeadersName` | CDI bean name of a `Supplier<Map<String, String>>` with the headers sent when fetching the agent card |
| `streamingClientListenerName` | CDI bean name of an `A2AStreamingClientListener` called on each update event of a streaming response; it can stop consuming the stream early |

Unlike the beans named on the other agents, these must be resolvable, or the creation fails: the client customizer
and the agent card headers set how the remote agent is reached, often with its authentication, so that ignoring them
would only defer the failure to the first call. The streaming client listener follows the same rule.

## Other Options

| Attribute | Available On | Description |
|-----------|--------------|-------------|
| `compensateOnError` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor | When an agent of the hierarchy fails, compensates the previous successful tool invocations that declare a `@CompensateFor` action, in reverse order. Defaults to `false` |
| `resolutionTimeoutSeconds` | MCP client, A2A | Timeout to resolve the remote tool or agent card; `-1` keeps the framework default |
| `defaultMemoryIdSupplierName` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor | CDI bean name of a `Supplier<Object>` giving the memory id of an invocation whose method has no `@MemoryId` parameter, so that its agentic scope is kept under that id |
| `executorName` | Parallel, ParallelMapper | CDI bean name of the `Executor` that runs the sub-agents in parallel |
| `requestGeneratorName` | Supervisor | CDI bean name of a `Function<AgenticScope, String>` generating the request sent to the supervisor |
| `requestParametersName` | Decision | CDI bean name of the `DecisionRequestParameters` sent to the decision model |

Except on A2A agents, a bean name that cannot be resolved is logged as a warning and ignored. `"#default"` selects the
default bean of the attribute's type; a bean of a parameterized type, such as `Function<AgenticScope, String>`, cannot
be found that way and must be named.

## Helper Beans

`helperNames` lists CDI beans used as LangChain4j *helper objects* of the agent. Their instance methods carry the
LangChain4j declarative helper annotations and can use injected fields, where the plain declarative API needs
`static` methods on the agent interface. Parameters are resolved as for the static form, for example from the
`AgenticScope` with `@V`.

```java
@ApplicationScoped
@Named("reviewHelpers")
public class ReviewHelpers {

    @Inject
    ReviewPolicy policy;

    @ExitCondition
    public boolean goodEnough(@V("score") double score) {
        return score >= policy.minimumScore();
    }

    @Output
    public String output(@V("draft") String draft) {
        return draft;
    }
}

@RegisterLoopAgent(
    subAgentNames = {"scorer", "editor"},
    maxIterations = 5,
    helperNames = {"reviewHelpers"}
)
public interface ReviewLoop {
    String review(@V("draft") String draft);
}
```

| Topology | Helper annotations |
|----------|--------------------|
| Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor | `@Output`, `@ErrorHandler`, `@BeforeCall`, `@AgentListenerSupplier`, `@ActivationCondition` |
| Loop | `@ExitCondition` |
| Parallel, ParallelMapper | `@ParallelExecutor` |
| Planner | `@PlannerSupplier` |
| Supervisor | `@ChatModelSupplier`, `@ChatMemoryProviderSupplier`, `@SupervisorRequest` |
| Simple (entry method annotated with `@Agent`) | `@ChatModelSupplier`, `@ToolsSupplier`, `@ToolProviderSupplier`, `@ChatMemorySupplier` and the other AI agent suppliers |
| Decision | `@DecisionModelSupplier`, `@DecisionThresholdSupplier`, `@AgentListenerSupplier`, `@ActivationCondition` |

Rules:

- A helper method cannot be `private` or `final`: the container proxy could not override it.
- The beans are looked up once, when the agent is created, and shared by all its invocations. Use a normal scope
  such as `@ApplicationScoped`, or make the bean thread-safe.
- An agent has one helper per annotation: declaring the same annotation on a static method of the interface and on a
  helper bean, or on two helper beans, fails at creation with an `AgenticSystemConfigurationException`. Only an
  annotation that can be repeated, such as `@ActivationCondition`, can have several helpers.
- The agent is built by the `WorkflowAgentsBuilder` registered with LangChain4j, if any, also when it has helper
  beans: the builders it returns must extend `AbstractServiceBuilder` to take them.
- Do not configure the same hook both with a helper method and with a `*Name` attribute.
- `helperNames` is not available on A2A, MCP client and human-in-the-loop agents, and is ignored with a warning on a
  simple agent whose entry method is not annotated with `@Agent`.

## Example: Sequence Agent

```java
@RegisterSequenceAgent(
    name = "pipeline",
    subAgentNames = {"step1", "step2", "step3"},
    errorHandlerName = "pipelineErrorHandler",
    beforeCallName = "pipelineSetup",
    outputProviderName = "pipelineOutput"
)
public interface PipelineAgent {}
```

## Example: Parallel Agent

```java
@RegisterParallelAgent(
    name = "research",
    subAgentNames = {"webSearch", "docSearch", "codeSearch"},
    outputKey = "researchResults"
)
public interface ResearchAgent {}
```

## Example: Conditional Agent

```java
@RegisterConditionalAgent(
    name = "router",
    subAgentNames = {"faqAgent", "bookingAgent"},
    conditionNames = {"isQuestion", "isBooking"},
    conditionDescriptions = {"the request is a question", "the request is a booking"},
    otherwiseSubAgentName = "supportAgent"
)
public interface RouterAgent {
    String route(@V("request") String request);
}

@ApplicationScoped
public class RouterConditions {

    @Produces
    @Named("isBooking")
    Predicate<AgenticScope> isBooking() {
        return scope -> "booking".equals(scope.readState("intent"));
    }
}
```

`conditionNames` names one `Predicate<AgenticScope>` bean per sub-agent, in the order of `subAgentNames`. A sub-agent
runs only when its condition is true; a blank entry makes it run always. Without `conditionNames` every sub-agent
runs. Creation fails when the number of conditions differs from the number of sub-agents, or when a condition bean
cannot be resolved.

`otherwiseSubAgentName` names the sub-agent that runs when none of the conditions is true. It requires
`conditionNames`, and never runs when one of them is blank, since a blank condition is always true.
