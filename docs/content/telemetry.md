---
title: Telemetry
description: OpenTelemetry-based observability for AI service calls -- metrics, traces, and token usage.
layout: page
---

# Telemetry

The `langchain4j-cdi-telemetry` module integrates MicroProfile Telemetry (OpenTelemetry) with your AI services. It provides automatic instrumentation for request/response times, success/failure rates, and token usage.

## Setup

```xml
<dependency>
    <groupId>dev.langchain4j.cdi.mp</groupId>
    <artifactId>langchain4j-cdi-telemetry</artifactId>
    <version>$\{langchain4j-cdi.version}</version>
</dependency>
```

## What Gets Instrumented

The telemetry module automatically tracks:

- **Spans** for each AI service method invocation
- **Request duration** metrics
- **Token usage** (input/output/total tokens)
- **Success/failure rates**
- **GenAI exception semantics** following OpenTelemetry Semantic Conventions

## Agent Spans

`SpanAgentListener` is an `AgentListener` bean that traces agents. Set it on an agent with `agentListenerName`:
`"#default"` selects it when it is the only `AgentListener` bean of the application.

```java
@RegisterSupervisorAgent(
    subAgentNames = {"booking", "billing"},
    agentListenerName = "#default"
)
public interface SupportSupervisor {
    String handle(@V("request") String request);
}
```

| Span | When | Main attributes |
|------|------|-----------------|
| `invoke_agent <agent name>` | After each agent invocation, or when it fails | `gen_ai.agent.name`, `gen_ai.agent.id`, `gen_ai.conversation.id`, the request and response attributes of the chat model |
| `plan <agent name>` | Each time the planner of an agentic pattern calls a model itself, like a supervisor choosing the next agent | The same agent attributes, `gen_ai.response.model`, `gen_ai.usage.input_tokens`, `gen_ai.usage.output_tokens`; for a chat model also `gen_ai.response.id` and `gen_ai.response.finish_reasons` |

A `plan` span covers the chat or decision model that the planner calls, not the models of its sub-agents, which are
traced by their own `invoke_agent` spans. It requires LangChain4j 1.25.0 or later.

Two things to know when reading these spans:

- **They have no meaningful duration.** LangChain4j notifies the listener once the agent has answered, or once the
  model has answered the planner, so an `invoke_agent` or `plan` span starts and ends at that moment. Use it for what
  happened and for the token usage, not for timing. The `chat` and `decision` spans of the model listeners measure
  the duration of the model calls.
- **A model call of a planner can appear twice.** When the chat or decision model that the planner calls also has
  the span listener of this module (`GenAISpanChatModelListener` or `GenAISpanDecisionModelListener`), the same call
  is traced as a `chat` or `decision` span, with its duration and request attributes, and as a `plan` span, with the
  agent it was made for. Count the tokens from one of the two operations only, for example by filtering on
  `gen_ai.operation.name`.

## Semantic Conventions

The telemetry follows the [OpenTelemetry Semantic Conventions for GenAI](https://github.com/open-telemetry/semantic-conventions-genai):

| Attribute | Description |
|-----------|-------------|
| `gen_ai.system` | The AI system (e.g., `openai`) |
| `gen_ai.request.model` | Model name used for the request |
| `gen_ai.usage.input_tokens` | Number of input tokens |
| `gen_ai.usage.output_tokens` | Number of output tokens |
| `gen_ai.response.finish_reasons` | Why the model stopped generating |

## Configuration

OpenTelemetry configuration is done via standard MicroProfile Config / environment variables:

```properties
otel.exporter.otlp.endpoint=http://localhost:4317
otel.service.name=my-ai-service
otel.traces.exporter=otlp
otel.metrics.exporter=otlp
```
