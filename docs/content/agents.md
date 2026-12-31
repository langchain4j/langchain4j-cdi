---
title: Agent Orchestration
description: Wire multi-agent topologies using CDI annotations -- sequence, loop, parallel, supervisor, and more.
layout: page
---

# Agent Orchestration

LangChain4j CDI provides one stereotype annotation per agent topology. Each annotation declares an agent with topology-specific behavior; all but `@RegisterRegistryAgent` share a common set of attributes.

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
| `@RegisterDecisionAgent` | Single call to a `DecisionModel`, see [Decision Agents](#decision-agents) |
| `@RegisterRegistryAgent` | Agent taken already built from the LangChain4j `AgentsRegistry` |

## Common Attributes

Every topology except Registry, whose annotation only has `scope`, `name` and `registryName`, shares these
attributes:

| Attribute | Type | Default | Description |
|-----------|------|---------|-------------|
| `scope` | `Class<? extends Annotation>` | `ApplicationScoped.class` | CDI scope. On a composed agent it also sets how long the `AgenticScope` lives, see [Scoped Agents](#scoped-agents) |
| `name` | `String` | `""` | Agent name, also the CDI bean name with which another agent lists it in `subAgentNames` |
| `description` | `String` | `""` | Agent description |
| `outputKey` | `String` | `""` | Key for storing output in `AgenticScope` |
| `typedOutputKey` | `Class<? extends TypedKey<?>>` | `Agent.NoTypedKey.class` | Type-safe output key |
| `optional` | `boolean` | `false` | Skip silently when arguments are missing |
| `summarizedContext` | `String[]` | `{}` | Agent names whose context to summarize and inject into the prompt. Used only by a Simple agent with an `@Agent` method; deprecated on the other topologies, where it is ignored with a warning. Not on Decision agents |
| `agentListenerName` | `String` | `""` | CDI bean name of an `AgentListener` |

`async` (`boolean`, default `false`) runs the agent asynchronously when it is invoked as a sub-agent. It is available
on Simple, A2A, MCP client, human-in-the-loop and Decision agents.

## Scoped Agents

The CDI scope of a composed agent (Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor) sets how
long its `AgenticScope`, the state its sub-agents share, is kept:

| `scope` | `AgenticScope` |
|---------|----------------|
| `@ApplicationScoped` (default), `@Singleton`, `@Dependent` | A new one for each invocation |
| Any other, such as `@RequestScoped`, `@SessionScoped` or a custom scope | One per bean instance, shared by its invocations and deleted when the container destroys the instance |

```java
@RegisterSequenceAgent(
    scope = RequestScoped.class,
    subAgentNames = {"researcher", "writer"},
    outputKey = "article"
)
public interface ArticlePipeline {
    String write(@V("topic") String topic);
}
```

```java
@RegisterSimpleAgent(name = "writer", chatMemoryProviderName = "memories", outputKey = "article")
public interface Writer {
    @Agent
    @UserMessage("Write about {{topic}}")
    String write(@MemoryId Object memoryId, @V("topic") String topic); // the id comes from the AgenticScope
}
```

Two calls to `ArticlePipeline.write` in the same request share one `AgenticScope`: the second sees what the first left
in it. The next request starts with an empty one.

- Each bean instance has a generated memory id. A sub-agent with a `chatMemoryProviderName` and a `@MemoryId`
  parameter gets its chat memory under that id, so it remembers the previous calls on the instance. When the instance
  is destroyed, that chat memory is cleared, which also deletes its messages from the `ChatMemoryStore`.
- A sub-agent without a `@MemoryId` parameter uses a single chat memory, with the id `"default"`, for all its callers.
  That one is not tied to the bean instance.
- The scopes can be mixed: an `@ApplicationScoped` agent can run `@RequestScoped` sub-agents, and a `@SessionScoped`
  agent keeps what a `@RequestScoped` sub-agent said in the previous requests of the session, provided the
  `ChatMemoryProvider` or its `ChatMemoryStore` outlives the request.
- The context of a sub-agent must be active on the thread that runs it. A `@RequestScoped` sub-agent of a parallel agent
  fails with a `ContextNotActiveException` on the default executor: keep the sub-agents of parallel agents, and the
  `async` ones, `@ApplicationScoped`.
- A `@MemoryId` parameter on the composed agent itself, or `defaultMemoryIdSupplierName`, takes precedence. What is
  kept under such an id belongs to the application, and is not deleted with the bean instance.
- To start afresh earlier, for example for a "new conversation" button, call `deleteAgenticScope(memoryId)`: a composed
  agent whose interface extends `AgenticScopeAccess` has this method. It deletes the `AgenticScope` and the messages its
  sub-agents hold for that memory id.
- Only the scope of the agent that is called counts: a composed agent run as a sub-agent works on the `AgenticScope`
  of its caller. The same agent called directly keeps its own.
- Calls made at the same time on one instance, for example by two requests of one session, run one after the other,
  since they share the `AgenticScope`: the second waits until the first ends, model calls included. Calls with a memory
  id of the application (`@MemoryId` or `defaultMemoryIdSupplierName`) do not wait: do not make two at the same time
  with the same id. An agent must not be called again by one of its own sub-agents from another thread, which would wait
  forever.
- A `@SessionScoped` agent can be used in an application whose sessions are passivated (`<distributable/>` in
  `web.xml`), on the Jakarta EE servers. The session only holds a reference: the agent stays in the memory of the
  server, with its `AgenticScope`, until the session ends. After a restart, or on another server of a cluster, the
  session keeps its other data but the agent starts with an empty `AgenticScope`. In a cluster, use sticky sessions: an
  agent left on a server by a failover stays in its memory until the application stops or the session comes back. If the
  agent was used on the other server and the session was saved after that, it starts afresh again instead of going back
  to the state it had there.
- An `@ApplicationScoped` agent does not clear the chat memory its sub-agents create for each invocation when they have a
  `@MemoryId` parameter: LangChain4j deletes the `AgenticScope` at the end of the invocation, not the messages.
- With a global `AgenticScopeStore`, the `AgenticScope` of an instance is saved under its generated id. It stays in the
  store if the application stops before the instance is destroyed.

> **Upgrading from 1.6.0 or earlier:** the scope of a composed agent had no effect on its `AgenticScope`, which was new
> for each invocation. To keep that with a `@RequestScoped` agent, use `@ApplicationScoped` or `@Dependent`.

## Hook Attributes

Some topologies support callback hooks resolved as CDI beans by name:

| Attribute | Bean Type | Available On |
|-----------|-----------|------------|
| `errorHandlerName` | `Function<ErrorContext, ErrorRecoveryResult>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `outputProviderName` | `Function<AgenticScope, Object>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `beforeCallName` | `Consumer<AgenticScope>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |

## Topology Attributes

Each topology also has attributes of its own. The composed topologies (Sequence, Loop, Parallel, ParallelMapper,
Conditional, Planner, Supervisor) list their sub-agents by CDI bean name in `subAgentNames`.

A composed agent can be the sub-agent of another one. It is then looked up at each execution, so that with a scope
narrower than its caller, such as `@RequestScoped`, the agent of the current request runs. The caller can be
created outside of a request, at startup for instance, but running the sub-agent without an active request
fails with a `ContextNotActiveException`; this includes the threads of a parallel topology to which the request
context is not propagated.

| Topology | Attribute | Default | Description |
|----------|-----------|---------|-------------|
| Simple | `chatModelName`, `streamingChatModelName`, `chatMemoryName`, `chatMemoryProviderName`, `contentRetrieverName`, `retrievalAugmentorName`, guardrails | | As on `@RegisterAIService`, see [AI Services]({site.url('ai-services')}) |
| Simple | `tools`, `toolNames`, `toolProviderName` | | Tool classes, tool beans by CDI name, and a tool provider; all are applied together. See [Simple Agent Tool Options](#simple-agent-tool-options) |
| Loop | `maxIterations` | `10` | Maximum number of iterations |
| Loop | `exitConditionName` | `""` | CDI bean name of a `Predicate<AgenticScope>` or `BiPredicate<AgenticScope, Integer>` that ends the loop early |
| Loop | `exitConditionDescription` | `""` | Description of the exit condition |
| Loop | `testAfterEachIteration` | `false` | When `true`, the exit condition is tested only at the end of each iteration; by default it is tested after each sub-agent |
| ParallelMapper | `itemsKey` | required | Key of the `AgenticScope` holding the list of items; the first entry of `subAgentNames` is applied to each item |
| Conditional | `conditionNames`, `conditionDescriptions`, `otherwiseSubAgentName` | | Routing conditions, see [Example: Conditional Agent](#example-conditional-agent) |
| Planner | `plannerName` | `""` | CDI bean name of the `Planner`; when blank, the interface must declare a `@PlannerSupplier` method |
| Supervisor | `chatModelName` | `"#default"` | CDI bean name of the chat model of the supervisor |
| Supervisor | `chatMemoryProviderName` | `""` | CDI bean name of the chat memory provider of the supervisor |
| Supervisor | `maxAgentsInvocations` | `10` | Maximum number of sub-agent invocations |
| Supervisor | `supervisorContext` | `""` | Additional context added to the prompt of the supervisor |
| Supervisor | `supervisorContextStrategy` | `CHAT_MEMORY` | What the supervisor knows of its sub-agents: `CHAT_MEMORY`, `SUMMARIZATION` or `CHAT_MEMORY_AND_SUMMARIZATION` |
| Supervisor | `supervisorResponseStrategy` | `LAST` | What the supervisor returns: `LAST` (the response of the last sub-agent), `SUMMARY` (a summary of the interaction) or `SCORED` (the better of the two, scored by the LLM) |
| A2A | `a2aServerUrl` | required | URL of the remote A2A server, see [A2A Agent Options](#a2a-agent-options) |
| MCP client | `mcpClientName` | required | CDI bean name of the MCP client |
| MCP client | `mcpToolName` | required | Name of the tool of the MCP server that the agent invokes |
| MCP client | `mcpInputKeys` | `{}` | Keys of the `AgenticScope` passed as the arguments of the tool |
| Human-in-the-loop | `askUser` | `""` | Name of the static method of the interface, taking an `AgenticScope` and returning a `String`, that asks the user; when blank, the only such method is used |
| Decision | `decisionModelName`, `thresholdProviderName`, `threshold`, `requestParametersName` | | See [Decision Agents](#decision-agents) |
| Registry | `registryName` | required | Name of the agent in the `AgentsRegistry`, see [Registry Agents](#registry-agents) |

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

## Decision Agents

`@RegisterDecisionAgent` declares an agent whose implementation is a single call to a LangChain4j `DecisionModel`
instead of a chat model. Its interface is a [decision service]({site.url('decision-services')}) interface: the method
carries `@Decide`, and its arguments are read from the `AgenticScope` with `@V`.

```java
@RegisterDecisionAgent(
    name = "spamFilter",
    description = "Checks whether a message is spam",
    outputKey = "spam",
    threshold = 0.8
)
public interface SpamFilter {

    @Decide("Is this message spam?")
    boolean isSpam(@V("message") String message);
}

@RegisterSequenceAgent(subAgentNames = {"spamFilter", "replier"}, outputKey = "reply")
public interface MailAgent {
    String handle(@V("message") String message);
}
```

The return type sets the questions asked to the model: `boolean`, an enum, `YesNoAnswer`, `Choice<E>`, `Scale<E>`, or
an object whose fields are of those types, optionally wrapped in `DecisionResult`. The answer is written as it is to
the output key, with its probabilities, so that activation conditions, exit conditions and the agents that follow can
read it. A decision agent has no chat memory, tools, retrieval or guardrails, and its method cannot return a
`CompletableFuture`: use `async` instead.

| Attribute | Default | Description |
|-----------|---------|-------------|
| `decisionModelName` | `"#default"` | CDI bean name of the `DecisionModel`. When blank, a `@DecisionModelSupplier` method, on the interface or on a [helper bean](#helper-beans), must supply it |
| `threshold` | unset (0.5) | Probability of "yes" from which a `boolean` answer is `true`, between 0 and 1. Thresholds are specific to a decision model and to its version |
| `thresholdProviderName` | `""` | CDI bean name of a `ThresholdProvider`, instead of a fixed `threshold`; setting both fails the creation of the agent |
| `requestParametersName` | `""` | CDI bean name of the `DecisionRequestParameters` sent to the decision model |

Decision agents also take `async`, `helperNames` and the activation condition attributes. They have no
`summarizedContext`.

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

The tools of a simple agent come from `tools` (tool classes, taken from the CDI container when they are beans),
`toolNames` (CDI bean names of tool objects, which `@RegisterAIService` does not have), `toolProviderName` and
`toolProviderNames`. All of them are applied together; a tool name declared twice makes LangChain4j fail at runtime.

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
| `defaultMemoryIdSupplierName` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor | CDI bean name of a `Supplier<Object>` giving the memory id of an invocation whose method has no `@MemoryId` parameter, so that its agentic scope is kept under that id. It replaces the id of the bean instance of a [scoped agent](#scoped-agents) |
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
