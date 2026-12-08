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
| `summarizedContext` | `String[]` | `{}` | Agent names whose context to summarize and inject |
| `agentListenerName` | `String` | `""` | CDI bean name of an `AgentListener` |

## Hook Attributes

Some topologies support callback hooks resolved as CDI beans by name:

| Attribute | Bean Type | Available On |
|-----------|-----------|------------|
| `errorHandlerName` | `Function<ErrorContext, ErrorRecoveryResult>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `outputProviderName` | `Function<AgenticScope, Object>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `beforeCallName` | `Consumer<AgenticScope>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner |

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
  helper bean, or on two helper beans, fails at creation.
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
    routerName = "intentRouter",
    subAgentNames = {"faqAgent", "bookingAgent", "supportAgent"}
)
public interface RouterAgent {}
```
