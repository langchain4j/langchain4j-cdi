---
layout: post
title: 'LangChain4j CDI 1.6.0 Released'
date: 2026-12-15
tags: release langchain4j cdi
synopsis: 'LangChain4j CDI 1.6.0 ships decision and registry agents, helper beans, activation conditions, conditional routing, tool guardrails, tool-loop settings, planner tracing, MCP Java annotations 1.1.0 and LangChain4j 1.25.0.'
author: ehsavoie
---

LangChain4j CDI 1.6.0 is available. This release builds on LangChain4j 1.25.0. It adds two agent types and lets CDI beans
configure much more of an agentic system. AI services gain tool guardrails and control of the tool-calling loop.
Agentic planners are now traced, and the MCP server moves to MCP Java annotations 1.1.0.

## What's New

### Decision Agents

`@RegisterDecisionAgent` declares an agent backed by a LangChain4j `DecisionModel`. Like any other agent, it can be
used as a sub-agent of a sequence, a loop or a supervisor, and writes its answer to the `AgenticScope`.

```java
@RegisterDecisionAgent(outputKey = "spam")
public interface SpamFilter {

    @Agent
    @Decide("Is this message spam?")
    YesNoAnswer isSpam(@V("message") String message);
}
```

`decisionModelName`, `thresholdProviderName`, `threshold` and `requestParametersName` configure the decision model and
its request. Decision services, declared with `@RegisterDecisionService`, now have their own
[Decision]({site.url('decision-services')}) page in the documentation.

### Registry Agents

`@RegisterRegistryAgent` exposes, as a CDI bean, an agent that is already built and registered in the LangChain4j
`AgentsRegistry`. It can then be listed by name in `subAgentNames`:

```java
@RegisterRegistryAgent(name = "translator", registryName = "shared-translator")
public interface TranslatorAgent {}

@RegisterSequenceAgent(subAgentNames = {"writer", "translator"}, outputKey = "translation")
public interface PublishingAgent {
    String publish(@V("topic") String topic);
}
```

### Non-AI Agents as Sub-Agents

A step of an agentic system written in plain Java needs no stereotype: any named CDI bean with a method annotated with
`@Agent` can be listed in `subAgentNames`. The method runs on the bean, so it can use injected fields.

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
}
```

### Helper Beans

LangChain4j's declarative agent API puts its hooks (`@Output`, `@ExitCondition`, `@ErrorHandler`, `@BeforeCall`,
`@ChatModelSupplier`, ...) on `static` methods of the agent interface. With `helperNames`, they can now be instance
methods of CDI beans, which can use injection:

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
}

@RegisterLoopAgent(subAgentNames = {"scorer", "editor"}, maxIterations = 5, helperNames = {"reviewHelpers"})
public interface ReviewLoop {
    String review(@V("draft") String draft);
}
```

Helper beans are available on simple, composed, supervisor, planner and decision agents. See
[Helper Beans]({site.url('agents')}#helper-beans) for the annotations each topology supports.

### Activation Conditions and Conditional Routing

`activationConditionName` names a `Predicate<AgenticScope>` bean that decides whether an agent runs when it is invoked
as a sub-agent. It is available on every topology except Registry.

`@RegisterConditionalAgent` now routes with CDI beans too: `conditionNames` gives one condition per sub-agent, and
`otherwiseSubAgentName` names the sub-agent that runs when none of them is true.

```java
@RegisterConditionalAgent(
    subAgentNames = {"faqAgent", "bookingAgent"},
    conditionNames = {"isQuestion", "isBooking"},
    otherwiseSubAgentName = "supportAgent"
)
public interface RouterAgent {
    String route(@V("request") String request);
}
```

### Tool Guardrails

AI services and simple agents can now guard their tool calls, with the tool guardrails of LangChain4j 1.25.0. A
`ToolInputGuardrail` checks the arguments before the tool runs and can reject or rewrite them. A `ToolOutputGuardrail`
checks the result before the LLM gets it. They apply to every tool of the service, and can be given by class or by
bean name:

```java
@RegisterAIService(
    tools = \{FileTools.class},
    toolInputGuardrailNames = {"noPathTraversal"},
    toolOutputGuardrails = \{SecretsRedactingGuardrail.class}
)
public interface FileAssistant {
    String chat(String userMessage);
}
```

Guardrails declared on a single tool with `@ToolInputGuardrails` or `@ToolOutputGuardrails` are CDI beans as well. All
guardrail classes are now created through LangChain4j's `ClassInstanceFactory` SPI, which replaces the custom guardrail
service builder of earlier versions.

### Tool Error Handlers and Tool-Loop Settings

`@RegisterAIService` and `@RegisterSimpleAgent` take new attributes to control how tools are called:

- `toolArgumentsErrorHandlerName` and `toolExecutionErrorHandlerName` name the handlers called when the LLM generates
  invalid arguments or a tool throws. When they are left blank, the handlers LangChain4j recommends are installed and
  logged.
- `maxToolCallingRoundTrips` limits the number of tool-calling round trips in one invocation.
- `executeToolsConcurrently` and `toolExecutorName` run the tool calls of one LLM response concurrently, optionally on
  an `Executor` bean.

### More Builder Settings as CDI Beans

Almost every setting of the LangChain4j builders can now be given as a CDI bean name:

- **AI services and simple agents:** `toolProviderNames`, `toolSearchStrategyName`,
  `hallucinatedToolNameStrategyName`, `inputGuardrailsConfigName`, `outputGuardrailsConfigName` and
  `systemMessageTransformerName`. Simple agents also take `contextName`.
- **Composed agents:** `defaultMemoryIdSupplierName` and `compensateOnError`.
- **Parallel agents:** `executorName`.
- **Supervisor agents:** `requestGeneratorName` and `beforeCallName`.
- **Decision agents:** `requestParametersName`.
- **A2A agents:** `tenant`, `resolutionTimeoutSeconds`, `clientCustomizerName`, `agentCardHeadersName` and
  `streamingClientListenerName`.
- **MCP client agents:** `resolutionTimeoutSeconds`.

A named bean that is missing or of the wrong type is now logged as a warning instead of being ignored silently. On A2A
agents, where these beans often carry authentication, creation fails instead.

### Planner Tracing

`SpanAgentListener`, from `langchain4j-cdi-telemetry`, now emits a `plan <agent name>` span each time the planner of an
agentic pattern calls a model itself, such as a supervisor choosing the next agent. The span carries the agent
attributes, the response model and the token usage. See [Agent Spans]({site.url('telemetry')}#agent-spans).

### MCP Java Annotations 1.1.0

The MCP server module now uses MCP Java annotations 1.1.0. The custom `@McpHeader` annotation is replaced by the
upstream `@McpParamHeader`, and header names are validated against the HTTP field-name syntax of RFC 9110:

```java
@Tool(name = "fetch_report", description = "Fetch a tenant's report")
public String fetchReport(
        @ToolArg(name = "tenantId", description = "Tenant identifier") @McpParamHeader("Tenant-Id") String tenantId,
        @ToolArg(name = "reportId", description = "Report identifier") String reportId) {
    // ...
}
```

### Fixes

- A simple agent with an `@Agent` method, used as a sub-agent, keeps the `outputKey`, `name`, `description`, `async`
  and `optional` declared on `@Agent`. Before, a result whose output key was set only on `@Agent` was lost.
- Helper beans of composed agents are applied through the `WorkflowAgentsBuilder` registered with LangChain4j, if any.
- `"#default"` and named bean resolution share one lookup, by type and then by name.

## Dependency Upgrades

| Dependency | From | To |
|---|---|---|
| LangChain4j | 1.22.0 | 1.25.0 |
| LangChain4j agentic, community, guardrails | 1.22.0-beta32 | 1.25.0-beta35 |
| MCP Java (`org.mcpjava`) | 1.0.0 | 1.1.0 |
| `microprofile-config-api` | 3.1.2 | 3.1.3 |
| `resteasy-bom` | 6.2.19.Final | 6.2.20.Final |
| `weld-junit5` | 4.0.5.Final | 4.0.6.Final |
| `jacoco-maven-plugin` | 0.8.15 | 0.8.16 |
| `cargo-maven3-plugin` | 1.10.29 | 1.10.30 |

## Upgrading

Update your dependency version to `1.6.0`:

```xml
<properties>
    <langchain4j-cdi.version>1.6.0</langchain4j-cdi.version>
</properties>
```

Check the following points when upgrading:

- **MCP server:** replace `@McpHeader("...")` with `@McpParamHeader("...")` from `org.mcpjava.server.tools`, and
  recompile your tools. Applications on the module path must require the `org.mcpjava.server` module.
- **Tool errors:** when an AI service has tools and no tool error handler is named, the LangChain4j recommended
  handlers are installed. Arguments errors are sent to the LLM, and a tool exception fails the invocation unless it
  implements `ToolErrorVisibleToLlm`. Name your own handler beans to choose another behavior.
- **Guardrails:** `CdiGuardrailServiceBuilderFactory`, `CdiGuardrailServiceBuilder` and `CdiGuardrailService` are
  removed. Applications that relied only on their `ServiceLoader` registration need no change.
- **`"#default"`:** it selects the default bean of the attribute's type. A bean of a parameterized type, such as a
  `Function<AgenticScope, String>`, cannot be found that way and must be named.
- **`summarizedContext`:** only a simple agent with an `@Agent` method uses it. It is deprecated on the other
  topologies, which always ignored it, and a warning is now logged when it is set there.

## Contributors

Thank you to everyone who contributed to this release:

- **@ehsavoie** -- agent and AI service features, tool guardrails, telemetry, MCP, the LangChain4j 1.23.0 and 1.24.1
  upgrades, and release coordination
- **@TheEliteGentleman** -- decision agents, the Decision documentation page, and the LangChain4j 1.25.0 upgrade
- **@dependabot** -- automated dependency upgrades

A special welcome to our two new contributors:

- **@edeandrea** -- replaced the custom guardrail service builder with a CDI `ClassInstanceFactory`
  ([#340](https://github.com/langchain4j/langchain4j-cdi/pull/340))
- **@dliubarskyi** -- fixed the CI and license badges of the README
  ([#357](https://github.com/langchain4j/langchain4j-cdi/pull/357))

Full release notes and the complete list of merged pull requests are available on the
[GitHub Releases page](https://github.com/langchain4j/langchain4j-cdi/releases/tag/1.6.0).
