---
title: Jakarta Agentic AI
description: Run Jakarta Agentic AI agents on LangChain4j, with tools, retrieval and guardrails behind LargeLanguageModel.
layout: page
---

# Jakarta Agentic AI

The `langchain4j-cdi-agentic-ai` module tree is an implementation of [Jakarta Agentic AI](https://jakarta.ee/specifications/agentic-ai/1.0/) with LangChain4j as the model provider. An agent is a CDI bean class annotated with `jakarta.ai.agent.Agent`; its methods are the phases of a workflow that a CDI event starts, and it talks to the model through the `jakarta.ai.agent.LargeLanguageModel` of the specification.

It is built against **1.0.0-RC1**, the first release candidate of the specification, staged in the Eclipse repository `https://repo.eclipse.org/repository/agentic-ai-maven2-staging/`. The API can still change until 1.0: since M1, `@HandleException` is renamed `@OnException` and `@Agent` is a stereotype whose default scope is `@WorkflowScoped`.

| | |
|---|---|
| Specification | Jakarta Agentic AI 1.0.0-RC1 (`jakarta.agentic-ai:jakarta.agentic-ai-api`) |
| TCK | The 1.0.0-RC1 TCK passes on Weld (embedded) and on WildFly 38, with either extension |
| Runtimes | Portable CDI extension: WildFly, Open Liberty, Payara 6, GlassFish, Weld SE. Build-compatible extension: Quarkus, Helidon. The same scenarios are run as integration tests on WildFly, Open Liberty, Payara, Quarkus and Helidon |

> **Two annotations named `@Agent`.** `jakarta.ai.agent.Agent` goes on a **class** and makes it an agent of the specification. `dev.langchain4j.agentic.Agent` goes on a **method** and belongs to the [agent topologies](/agents) of LangChain4j. They do not conflict, but an import of the wrong one compiles and does nothing.

## Quick Setup

```xml
<dependency>
    <groupId>dev.langchain4j.cdi</groupId>
    <artifactId>langchain4j-cdi-agentic-ai-portable-ext</artifactId>
    <version>$\{langchain4j-cdi.version}</version>
</dependency>
```

On Quarkus and Helidon, use the build-compatible extension instead:

```xml
<dependency>
    <groupId>dev.langchain4j.cdi</groupId>
    <artifactId>langchain4j-cdi-agentic-ai-build-compatible-ext</artifactId>
    <version>$\{langchain4j-cdi.version}</version>
</dependency>
```

Either one brings the API of the specification and `langchain4j-cdi-core`. Use one of them, not both. The application also needs:

- a LangChain4j `ChatModel` bean, declared as for any [AI service](/ai-services), for instance from [configuration](/configuration);
- a Jakarta JSON Binding implementation, which Jakarta EE servers and Helidon MP have; on Quarkus, add `io.quarkus:quarkus-jsonb`.

Package the jars with the application, in `WEB-INF/lib`. They are not meant to be a module shared by several applications of a server, nor to sit in the `lib` directory of an EAR whose agents are in web modules.

## An agent

```java
@Agent(description = "Checks a payment for fraud")
public class FraudAgent {

    @Trigger
    void onPayment(@Observes Payment payment) {
        // The workflow starts when a Payment is fired as a CDI event
    }

    @Decision
    Result check(Payment payment, LargeLanguageModel llm) {
        Verdict verdict = llm.query(
                "Is this payment fraudulent? Answer in JSON with the fields fraud and reason. {}",
                Verdict.class, payment);
        return new Result(!verdict.fraud(), verdict);
    }

    @Action
    Receipt accept(Payment payment) {
        return ledger.book(payment);
    }

    @Outcome
    void done(Receipt receipt) {
        notifications.send(receipt);
    }

    @OnException
    void failed(LLMException e, Payment payment) {
        reviews.queue(payment);
    }
}
```

```java
@Inject
Event<Payment> payments;

payments.fire(new Payment("p-1", 250));   // returns when the workflow has ended
```

What the extension does with such a class:

- An agent that declares no scope is `@WorkflowScoped`: one instance for each workflow, destroyed when the workflow ends. `@ApplicationScoped` is the other scope an agent may have.
- Its bean name is the name of the agent: `@Agent(name = ...)`, or the simple class name with its first letter in lower case.
- The workflow runs on the thread that fires the event: the `@Trigger` method, then the `@Decision` and `@Action` methods in order (`order`, else the order of declaration), then the `@Outcome` method. A decision that returns `false`, `null` or a `Result` that is not a success stops the workflow.
- Every phase is invoked on the container-managed instance: interceptors such as `@Transactional` apply to each of them.
- A parameter of a phase receives, by its type: the event, a value an earlier phase returned (the most recent one of that type), the `LargeLanguageModel`, or a CDI bean. Parameters are validated with Jakarta Validation when the application has it.
- An exception goes to the most specific `@OnException` method. When the handler returns, the workflow goes on with the next phase. An exception that no handler takes reaches the code that fired the event as an `ObserverException`, with the exception of the phase as its cause.

`@Agent` is a stereotype, so a bean defining annotation, but a runtime that reads bean defining annotations from an index of the application may not know it as one when the API is not part of that index (WildFly, when the API is a module of the server that the application does not import with its annotations). There, in a bean archive whose discovery mode is `annotated`, give the agent its scope (`@WorkflowScoped` or `@ApplicationScoped`) so that it is discovered. On Quarkus and Helidon this is not needed: the build-compatible extension puts `@WorkflowScoped` on the class of an agent that declares no scope. A stereotype that gives another default scope than `@WorkflowScoped` requires the agent to declare its scope, as CDI requires of any bean with two such stereotypes.

When the `@Trigger` method has several parameters, annotate the event with `@Observes`: the others then receive beans.

## The model

`LargeLanguageModel` sends its prompts to the default `ChatModel` bean of the application. To use another one, name it:

```properties
dev.langchain4j.cdi.agentic-ai.chat-model-name=my-model
```

- **Prompts.** `{}` placeholders are replaced by the parameters: text, numbers and enums as they are, other objects as JSON. Nothing else is added to the prompt.
- **Typed results.** `query(prompt, Verdict.class)` reads the answer with JSON Binding, so the prompt has to ask for JSON. An answer that cannot be read is an `LLMException`, and its exchange leaves the conversation like the one of a query that failed. What the tools did during that exchange is not undone.
- **Conversation.** The queries of one workflow are one conversation: the model is sent the earlier prompts of the workflow and its answers, up to 100 messages (`dev.langchain4j.cdi.agentic-ai.conversation-max-messages`). A query that fails is not part of it. Outside a workflow, and on another thread than the one the workflow runs on, a query stands alone.
- **Failures.** Whatever goes wrong with the model is an `LLMException`.
- **`unwrap(ChatModel.class)`** gives the LangChain4j chat model.

An application that provides its own `LargeLanguageModel` bean replaces this one. A model registered by another CDI extension has to be an alternative with a priority.

## Tools, retrieval and guardrails: `@LlmSettings`

The specification has no notion of tools or retrieval. `@LlmSettings`, on the class of an agent, gives the `LargeLanguageModel` of that agent what a LangChain4j [AI service](/ai-services) has, under the attribute names of `@RegisterAIService`:

```java
@Agent
@LlmSettings(
        chatModelName = "precise-model",
        systemMessage = "You check payments for fraud. Answer in JSON.",
        tools = CustomerHistory.class,
        contentRetrieverName = "fraudPolicies",
        outputGuardrails = JsonOnly.class)
public class FraudAgent {
    // ...
}
```

| Attribute | What it sets |
|---|---|
| `chatModelName` | The `ChatModel` bean of this agent. Empty: the one of the application |
| `systemMessage`, `systemMessageTransformerName` | The system message of each workflow of the agent |
| `tools`, `toolNames`, `toolProviderNames` | The tools the model may call, by class, by bean name, or from `ToolProvider` beans |
| `toolArgumentsErrorHandlerName`, `toolExecutionErrorHandlerName`, `hallucinatedToolNameStrategyName`, `toolSearchStrategyName` | How tool errors are handled |
| `maxToolCallingRoundTrips`, `executeToolsConcurrently`, `toolExecutorName` | The tool loop |
| `contentRetrieverName`, `retrievalAugmentorName` | Retrieval: what is found for a prompt is sent to the model with it |
| `inputGuardrails`, `inputGuardrailNames`, `inputGuardrailsConfigName`, `outputGuardrails`, `outputGuardrailNames`, `outputGuardrailsConfigName` | Guardrails on the prompts and on the answers |
| `toolInputGuardrails`, `toolInputGuardrailNames`, `toolInputGuardrailsConfigName`, `toolOutputGuardrails`, `toolOutputGuardrailNames`, `toolOutputGuardrailsConfigName` | Guardrails on every tool of the agent |
| `listenerNames` | `AiServiceListener` beans |

Bean names are resolved as everywhere in LangChain4j CDI: `"#default"`, a `$\{...}` configuration expression or a `#\{...}` EL expression.

The conversation of a workflow keeps each prompt as it was sent to the model: with what retrieval added, and as the input guardrails rewrote it. The system message is plain text, not a template.

A tool is obtained once for the agent and serves all its workflows, on every thread: make it stateless, or a bean with a normal scope. A tool, a tool provider, a retriever or a guardrail that is declared and cannot be found or created, a `systemMessage` that contains `\{\{`, and a tool class without a `@Tool` method are errors, the last two when the application is deployed, the others at each query of the agent, before the model is asked: the agent does not answer without what it declares. When both `retrievalAugmentorName` and `contentRetrieverName` are given, the augmentor is used and the retriever is not looked for.

A tool that itself queries the `LargeLanguageModel`, while the model waits for it or while the tool is created, makes a query that stands alone: it is not part of the conversation and does not use the settings of the agent.

## Running an agent from code

Firing the event gives nothing back. `AgentRunner` runs the workflow of an agent and returns what it produced:

```java
@Inject
AgentRunner agents;

WorkflowState state = agents.run(PricingAgent.class, order);
if (state.completed()) {
    Quote quote = state.lastResult(Quote.class).orElseThrow();
}
```

No CDI event is fired, so other observers of the event type are not notified. The status tells a workflow that ran to its end (`COMPLETED`) from one that a decision stopped (`STOPPED`). A workflow that fails throws a `WorkflowFailedException` whose cause is the exception of the phase.

## With the agent topologies of LangChain4j

**An agent as a sub-agent.** The bean name of an agent can be listed in the `subAgentNames` of a [topology](/agents). Its workflow runs when its turn comes, started with a value of the `AgenticScope`, and its result is written back to the scope:

```java
@Agent(description = "Prices an order")
@SubAgent(inputKey = "order", outputKey = "quote", outputType = Quote.class)
public class PricingAgent {

    @Trigger
    void onOrder(@Observes Order order) {}

    @Action
    Quote price(Order order, LargeLanguageModel llm) { /* ... */ }
}

@RegisterSequenceAgent(subAgentNames = \{"pricingAgent", "reviewer"}, outputKey = "review")
public interface OrderPipeline {
    String handle(@V("order") Order order);
}
```

`@SubAgent` is optional:

| Attribute | Default |
|---|---|
| `inputKey` | The simple name of the event class with its first letter in lower case (`order` for `Order`); when the scope has no such key, the one value of the scope that is of the event type |
| `outputKey` | The name of the agent |
| `outputType` | `Object`: the last value a phase returned. With a type, the most recent value of that type |

Only a workflow that ran to its end has a result. When a decision stops it, the output key is removed from the scope, as for any agent without output. A workflow that fails fails the sub-agent with the exception of the phase, which the error handler of the topology finds among the causes of what LangChain4j reports. This needs `langchain4j-agentic` and the LangChain4j CDI extension of your runtime.

**A topology or an AI service in a phase.** They are CDI beans, so a phase takes them as parameters, or the agent injects them:

```java
@Action
String dispatch(Rush rush, OrderPipeline pipeline) {
    return pipeline.handle(rush.order());
}
```

## On Quarkus and Helidon

The build-compatible extension does what the portable one does, with these differences:

- A parameter of a phase that no bean satisfies is found when the phase runs, not when the application is deployed.
- Quarkus removes, when the application is built, the beans that nothing injects, and the engine looks beans up. The extension keeps those it can see: the agents, the tool and guardrail classes that `@LlmSettings` names, the bean classes that phases take as parameters, and the bean classes that are a `LargeLanguageModel` or a `ChatModel`. Annotate the others with `@Unremovable`, or give them a bean name: a bean that a phase takes through an interface, a model that a producer method makes.
- An agent that was valid when the application was built and cannot be registered when it runs stops the start of the application.
- A private phase method runs without the interceptors of its class, and nothing warns about it.
- On Weld, so on Helidon, a phase that throws a `ReflectiveOperationException` reaches the code that fired the event with one more exception between the `ObserverException` and it.
- The event type of a `@Trigger` method is a class, or a parameterized type whose arguments are classes or wildcards; a type variable is an error.
- A native image is not supported: the phases are invoked by reflection, and their order of declaration is read from the class files.

Use one extension, not both. Where both kinds run (Weld), the deployment fails and says so.

## Example

`examples/quarkus-jakarta-agent` is a complete application on Quarkus: one agent that advises on the car to rent, a REST resource that fires its event, and the chat model declared in `application.properties`. `examples/wildfly-jakarta-agent` is the same agent as a WAR on WildFly, with the portable extension and the chat model declared in `META-INF/microprofile-config.properties`.

`examples/wildfly-jakarta-agent-pipeline` puts LangChain4j agents under a Jakarta agent, on WildFly: the action of the agent runs a `@RegisterSequenceAgent` of two agents.

## Limits

- An agent is a managed bean. An agent that is a session bean (`@Stateless`, `@Stateful`, `@Singleton` of Enterprise Beans) is a deployment error.
- A workflow lives on one thread. Tools executed concurrently, and the sub-agents of a parallel topology, do not see the `@WorkflowScoped` beans of the workflow that started them.
- The answer of the model for a typed result is not constrained by a JSON schema: it relies on the prompt.
- An AI service that LangChain4j CDI builds for an agent is internal: guardrails and listeners see its interface name, not the class of the agent.
- Payara Server 7 bundles its own implementation of the specification: do not deploy this one there.
- On Open Liberty, enable `jsonb-3.0` for the typed results of the model and for prompt parameters that are objects, `beanValidation-3.0` for validated parameters, and `concurrent-3.0` when agents are triggered by asynchronous events. A server with the whole Jakarta EE 10 platform has all three.
- An agent triggered by an asynchronous event runs on the thread the container notifies the observer on. On Open Liberty without `concurrent-3.0` that thread does not have the context of the application, which its validator needs. The parameters are then validated with the default configuration of Jakarta Validation instead, and a warning says so once; but a phase that declares a constraint fails there, because Open Liberty validates the methods of its beans itself. With `concurrent-3.0` nothing of this happens.

## The TCK

The module `langchain4j-cdi-agentic-ai-tck` runs the TCK of the specification on Weld and WildFly, against the portable extension by default. The profile `agentic-tck` selects WildFly, and adds the module `langchain4j-cdi-agentic-ai-tck-quarkus`, which runs it on Quarkus against the build-compatible extension:

```bash
# Weld, embedded in the JVM of the tests
mvn verify -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck -am

# WildFly, which the build downloads, starts and stops, then Quarkus
mvn verify -Pagentic-tck -am \
    -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck,langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck-quarkus

# WildFly only
mvn verify -Pagentic-tck -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck -am
```

Add `-Dtck.implementation=langchain4j-cdi-agentic-ai-build-compatible-ext` to run it against the build-compatible extension on Weld and WildFly too. The TCK passes in the five cases.

It runs 99 tests and skips none. The runner sets up the model behind the `LargeLanguageModel` as the TCK guide asks, so the TCK exercises the one described on this page.
