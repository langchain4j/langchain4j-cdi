---
title: Decision Services
description: Declare and configure decision service interfaces with @RegisterDecisionService for CDI injection.
layout: page
---

# Decision Services

Decision services answer questions with a LangChain4j `DecisionModel` instead of a chat model: each answer comes with
its probabilities. You declare a Java interface annotated with `@RegisterDecisionService`, and the CDI extension
creates a proxy implementation that delegates to LangChain4j's `DecisionServices` builder.

## Declaring a Decision Service

```java
@RegisterDecisionService(
    decisionModelName = "#default"
)
public interface SupportDesk {

    @Decide("Which intent best describes the user's request?")
    Choice<Intent> classifyIntent(String ticketText);

    @Decide("Is this customer message considered spam?")
    boolean isSpam(String ticketText);
}
```

The proxy is registered as a CDI bean and can be injected into any CDI-managed bean.

To use a decision as a step of an agentic system, declare it with `@RegisterDecisionAgent` instead: see
[Decision Agents]({site.url('agents')}#decision-agents).

## Annotation Attributes

| Attribute | Default | Description |
|-----------|---------|-------------|
| `scope` | `RequestScoped.class` | CDI scope of the decision service bean |
| `decisionModelName` | `"#default"` | Name of the `DecisionModel` CDI bean |
| `thresholdProviderName` | `""` | Name of the `ThresholdProvider` CDI bean, which gives the probability of "yes" from which a `boolean` answer is `true` (0.5 without one) |

A `@SessionScoped` decision service can be used in an application whose sessions are passivated, like a
[session-scoped AI service]({site.url('ai-services')}#session-scoped-services).

## Name Resolution

Attribute values are resolved using these patterns:

- `"#default"` -- Use the default CDI bean of that type
- `""` (empty) -- Ignore this dependency
- `"myBean"` -- Use the CDI bean named `myBean`
- `"$\{property.key}"` -- Resolved via MicroProfile Config (requires `langchain4j-cdi-config`)
- `"#\{el.expression}"` -- Evaluated as Jakarta EL (requires `langchain4j-cdi-el`)

## Configuration-Based Creation

Components can also be created from configuration properties:

```properties
# Using TypeSafe AI Jev Decision Model
dev.langchain4j.cdi.plugin.my-decision-model.class=dev.langchain4j.model.typesafe.TypeSafeDecisionModel
dev.langchain4j.cdi.plugin.my-decision-model.scope=jakarta.enterprise.context.ApplicationScoped
dev.langchain4j.cdi.plugin.my-decision-model.config.apiKey=$\{TYPESAFE_AI_API_KEY}
dev.langchain4j.cdi.plugin.my-decision-model.config.modelName=jev-latest
```

This requires that you import `langchain4j-typesafe` module.

### Special Lookup Values

- `lookup:@default` -- Select the default CDI bean
- `lookup:@all` -- All beans of this type as a list
- `lookup:<name>` -- Named bean lookup


