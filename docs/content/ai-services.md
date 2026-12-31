---
title: AI Services
description: Declare and configure AI service interfaces with @RegisterAIService for CDI injection.
layout: page
---

# AI Services

AI services are the primary integration point between LangChain4j and CDI. You declare a Java interface annotated with `@RegisterAIService`, and the CDI extension creates a proxy implementation that delegates to LangChain4j's `AiServices` builder.

## Declaring an AI Service

```java
@RegisterAIService(
    chatModelName = "#default",
    toolProviderName = "myTools",
    chatMemoryName = "chat-memory",
    contentRetrieverName = "retriever"
)
public interface ChatAiService {
    String chat(String userMessage);
}
```

The proxy is registered as a CDI bean and can be injected into any CDI-managed bean.

## Annotation Attributes

| Attribute | Description |
|-----------|-------------|
| `chatModelName` | Name of the `ChatModel` CDI bean |
| `streamingChatModelName` | Name of the `StreamingChatModel` CDI bean |
| `toolProviderName` | Name of the `ToolProvider` CDI bean |
| `toolProviderNames` | Names of more `ToolProvider` CDI beans, added to the one named by `toolProviderName` |
| `tools` | Array of tool classes (alternative to `toolProviderName`) |
| `toolArgumentsErrorHandlerName` | Name of the `ToolArgumentsErrorHandler` CDI bean, called when the LLM generates invalid tool arguments |
| `toolExecutionErrorHandlerName` | Name of the `ToolExecutionErrorHandler` CDI bean, called when a tool throws |
| `maxToolCallingRoundTrips` | Maximum number of LLM responses with tool calls in one invocation; `-1` keeps the LangChain4j default (100), any other value must be positive |
| `executeToolsConcurrently` | Executes the tool calls of one LLM response concurrently, on the default executor of LangChain4j |
| `toolExecutorName` | Name of the `Executor` CDI bean that runs the tool calls; setting it also enables concurrent execution. When it cannot be resolved, a warning is logged and `executeToolsConcurrently` applies |
| `toolSearchStrategyName` | Name of the `ToolSearchStrategy` CDI bean with which the LLM discovers the tools it needs instead of receiving them all upfront |
| `hallucinatedToolNameStrategyName` | Name of a `Function<ToolExecutionRequest, ToolExecutionResultMessage>` CDI bean that answers the LLM when it asks for a tool that does not exist |
| `chatMemoryName` | Name of the `ChatMemory` CDI bean |
| `chatMemoryProviderName` | Name of the `ChatMemoryProvider` CDI bean |
| `contentRetrieverName` | Name of the `ContentRetriever` CDI bean |
| `retrievalAugmentorName` | Name of the `RetrievalAugmentor` CDI bean |
| `moderationModelName` | Name of the `ModerationModel` CDI bean |
| `inputGuardrails` | Array of `InputGuardrail` classes |
| `inputGuardrailNames` | Names of `InputGuardrail` CDI beans |
| `outputGuardrails` | Array of `OutputGuardrail` classes |
| `outputGuardrailNames` | Names of `OutputGuardrail` CDI beans |
| `inputGuardrailsConfigName` | Name of the `InputGuardrailsConfig` CDI bean |
| `outputGuardrailsConfigName` | Name of the `OutputGuardrailsConfig` CDI bean, such as the maximum number of retries |
| `toolInputGuardrails` | Array of `ToolInputGuardrail` classes, applied to the arguments of every tool call |
| `toolInputGuardrailNames` | Names of `ToolInputGuardrail` CDI beans |
| `toolOutputGuardrails` | Array of `ToolOutputGuardrail` classes, applied to the result of every tool call |
| `toolOutputGuardrailNames` | Names of `ToolOutputGuardrail` CDI beans |
| `toolInputGuardrailsConfigName` | Name of the `ToolInputGuardrailsConfig` CDI bean |
| `toolOutputGuardrailsConfigName` | Name of the `ToolOutputGuardrailsConfig` CDI bean |
| `systemMessageTransformerName` | Name of a `UnaryOperator<String>` or `BiFunction<String, InvocationContext, String>` CDI bean that transforms the system message before each call to the LLM |
| `listenerNames` | Names of `AiServiceListener` CDI beans |

A bean named by `toolProviderName`, `toolProviderNames`, `toolSearchStrategyName`, `hallucinatedToolNameStrategyName`,
`inputGuardrailsConfigName`, `outputGuardrailsConfigName`, `toolInputGuardrailsConfigName`,
`toolOutputGuardrailsConfigName` or `systemMessageTransformerName` that cannot be resolved,
or that has the wrong type, is logged as a warning and ignored.

## Session-Scoped Services

`scope` is `@RequestScoped` by default. A `@SessionScoped` AI service can be used in an application whose sessions are
passivated (`<distributable/>` in `web.xml`), on the Jakarta EE servers. The session only holds a reference: the
service stays in the memory of the server, with the chat memories it holds, until the session ends. After a restart, or
on another server of a cluster, the session keeps its other data but the service is created again. Its conversation is
then lost, unless its chat memory is saved in a `ChatMemoryStore`. In a cluster, use sticky sessions: a service left on
a server by a failover stays in its memory until the application stops or the session comes back. If the service was
used on the other server and the session was saved after that, it is created again instead of going back to the
conversation it had there.

Do not give `@SessionScoped` to a component created from configuration, such as a `MessageWindowChatMemory`, in such an
application: it is not serializable, and WildFly then drops the whole session. Use a `@SessionScoped` AI service with a
`ChatMemoryProvider` that creates a chat memory at each call.

## Tool Error Handling

When an AI service has tools and a tool error handler attribute is left blank, the handler LangChain4j recommends is installed and an `INFO` message says so:

- **Arguments errors** -- the error is sent to the LLM, which can retry with corrected arguments.
- **Tool exceptions** -- the invocation fails, unless the exception implements `dev.langchain4j.exception.ToolErrorVisibleToLlm`, in which case its message is sent to the LLM.

To tell the LLM about a failure it can act on, throw such an exception from the tool, for example `throw ToolErrorVisibleToLlm.from("There is no booking with this number.")`. To choose another behavior, expose a handler as a named CDI bean and reference it:

```java
@Produces
@Named("sendToLlm")
ToolExecutionErrorHandler toolExecutionErrorHandler() {
    return ToolExecutionErrorHandler.sendExceptionMessageToLlm();
}

@RegisterAIService(tools = BookingTools.class, toolExecutionErrorHandlerName = "sendToLlm")
public interface ChatAiService { ... }
```

`@RegisterSimpleAgent` has the same two attributes.

## Name Resolution

Attribute values are resolved using these patterns:

- `"#default"` -- Use the default CDI bean of that type. A bean of a parameterized type, such as the
  `Function<ToolExecutionRequest, ToolExecutionResultMessage>` of `hallucinatedToolNameStrategyName`, cannot be found
  that way and must be named
- `""` (empty) -- Ignore this dependency
- `"myBean"` -- Use the CDI bean named `myBean`
- `"$\{property.key}"` -- Resolved via MicroProfile Config (requires `langchain4j-cdi-config`)
- `"#\{el.expression}"` -- Evaluated as Jakarta EL (requires `langchain4j-cdi-el`)

## Component Priority

When multiple component sources are specified:

- `RetrievalAugmentor` takes precedence over `ContentRetriever`
- `ToolProvider` is preferred over the `tools` array

## Configuration-Based Creation

Components can also be created from configuration properties:

```properties
dev.langchain4j.cdi.plugin.my-model.class=dev.langchain4j.model.openai.OpenAiChatModel
dev.langchain4j.cdi.plugin.my-model.scope=jakarta.enterprise.context.ApplicationScoped
dev.langchain4j.cdi.plugin.my-model.config.apiKey=$\{OPENAI_API_KEY}
dev.langchain4j.cdi.plugin.my-model.config.modelName=gpt-4o
```

### Special Lookup Values

- `lookup:@default` -- Select the default CDI bean
- `lookup:@all` -- All beans of this type as a list
- `lookup:<name>` -- Named bean lookup

## Guardrails

Guardrails validate messages before they are sent to the model (input) or before the response is returned (output). You can specify them by class or by CDI bean name:

```java
@RegisterAIService(
    inputGuardrails = \{NoEmptyMessageGuardrail.class},
    outputGuardrails = \{ContentFilterGuardrail.class}
)
public interface SafeChatService {
    String chat(String userMessage);
}
```

Or by named CDI bean:

```java
@RegisterAIService(
    inputGuardrailNames = {"noEmptyMessage"},
    outputGuardrailNames = {"contentFilter"}
)
public interface SafeChatService {
    String chat(String userMessage);
}
```

A guardrail class that is a CDI bean is taken from the container, so it can use injection; otherwise it is
instantiated with its no-arg constructor. LangChain4j creates guardrail classes through its `ClassInstanceFactory`
SPI, which this extension implements, so this also applies to the guardrails declared with LangChain4j's own
`@InputGuardrails` and `@OutputGuardrails` annotations on the interface or its methods.

If both class arrays and name arrays are specified for the same guardrail direction, the classes take precedence and
the names are ignored. A name that cannot be resolved is skipped with a warning.

## Tool Guardrails

Tool guardrails check the tool calls of the LLM, where the guardrails above check the messages. A `ToolInputGuardrail`
sees the arguments of a call before the tool runs: it can reject the call or rewrite its arguments. A
`ToolOutputGuardrail` sees the result before the LLM gets it: it can reject or replace it. They require LangChain4j
1.25.0 or later, where their API is still marked experimental.

```java
@ApplicationScoped
@Named("noPathTraversal")
public class NoPathTraversalGuardrail implements ToolInputGuardrail {

    @Override
    public ToolInputGuardrailResult validate(ToolInputGuardrailRequest request) {
        String path = String.valueOf(request.toolArgumentsAsMap().get("path"));
        return path.contains("..") ? failure("The path must not contain '..'") : success();
    }
}

@RegisterAIService(
    tools = \{FileTools.class},
    toolInputGuardrailNames = {"noPathTraversal"},
    toolOutputGuardrails = \{SecretsRedactingGuardrail.class}
)
public interface FileAssistant {
    String chat(String userMessage);
}
```

- `toolInputGuardrails` / `toolInputGuardrailNames` and `toolOutputGuardrails` / `toolOutputGuardrailNames` apply to
  **every** tool of the AI service, also to the tools of a tool provider. As for the other guardrails, a class that is
  a CDI bean is taken from the container, otherwise it is instantiated with its no-arg constructor; with both classes
  and names for one direction, the classes are used and a warning is logged; a name that cannot be resolved is skipped
  with a warning.
- To guard one tool only, put LangChain4j's `@ToolInputGuardrails` or `@ToolOutputGuardrails` on the `@Tool` method or
  on its class. The guardrail classes they list are also resolved as CDI beans, so they can use injection. They run
  together with the ones of the AI service.
- `toolInputGuardrailsConfigName` and `toolOutputGuardrailsConfigName` name the `ToolInputGuardrailsConfig` and
  `ToolOutputGuardrailsConfig` beans. For example, when an input guardrail rewrites the arguments of a call, the tool
  result tells the LLM so in a note; this turns the note off:

```java
@Produces
@ApplicationScoped
@Named("noRewriteNote")
ToolInputGuardrailsConfig noRewriteNote() {
    return ToolInputGuardrailsConfig.builder().argumentsRewriteNoteEnabled(false).build();
}
```

On Quarkus, a guardrail bean that is only listed by class (in `toolInputGuardrails`, or in `@ToolInputGuardrails` on a
tool) is removed as unused by ArC, and is then instantiated without injection. Give it a `@Named` qualifier or mark it
`@Unremovable`.

## AI Service Listeners

You can register `AiServiceListener` CDI beans on a specific AI service via the `listenerNames` attribute. Each listener receives lifecycle events (request issued, response received, errors, tool executions, etc.) scoped to that service only.

```java
@ApplicationScoped
@Named("chatLogger")
public class ChatLogger implements AiServiceResponseReceivedListener {

    @Override
    public void onEvent(AiServiceResponseReceivedEvent event) {
        System.out.printf("Method %s responded in context %s%n",
            event.invocationContext().methodName(),
            event.invocationContext().chatMemoryId());
    }
}
```

```java
@RegisterAIService(listenerNames = {"chatLogger"})
public interface ChatService {
    String chat(String userMessage);
}
```

Multiple listeners can be registered on the same service. The listener interfaces available from LangChain4j include:

| Listener Interface | Event Class | Description |
|-------------------|-------------|-------------|
| `AiServiceStartedListener` | `AiServiceStartedEvent` | AI service method invoked |
| `AiServiceRequestIssuedListener` | `AiServiceRequestIssuedEvent` | Chat request about to be sent |
| `AiServiceResponseReceivedListener` | `AiServiceResponseReceivedEvent` | Chat response received |
| `AiServiceCompletedListener` | `AiServiceCompletedEvent` | AI service method returned |
| `AiServiceErrorListener` | `AiServiceErrorEvent` | Error occurred |
| `ToolExecutedEventListener` | `ToolExecutedEvent` | Tool executed |
| `GuardrailExecutedListener` | `GuardrailExecutedEvent` | Guardrail executed |

## Capturing Model Thinking

Some models (Claude with extended thinking, OpenAI with reasoning, etc.) return "thinking" or reasoning content alongside their response. LangChain4j CDI provides two ways to capture this content.

### Using `@OnThinking` (inline handler)

Declare a `static void` method on the AI service interface annotated with `@OnThinking`. It is called after every non-streaming response that carries thinking content.

```java
@RegisterAIService
public interface MathAssistant {

    String solve(String problem);

    @OnThinking
    static void onThinking(ThinkingEmitted event) {
        System.out.printf("[%s] Thinking: %s%n",
            event.methodName(), event.text());
    }
}
```

The `ThinkingEmitted` event provides:

| Method | Description |
|--------|-------------|
| `text()` | The thinking/reasoning text |
| `methodName()` | The AI service method that produced it |
| `serviceClass()` | The AI service interface class |
| `memoryId()` | The chat memory ID (nullable) |
| `capturedAt()` | Timestamp of the event |

Constraints:
- The method must be `static` and return `void`
- It must accept a single `ThinkingEmitted` parameter
- Only one `@OnThinking` method is allowed per interface

### Using `listenerNames` (CDI bean)

For more flexibility, register a named CDI bean implementing `AiServiceResponseReceivedListener` and extract thinking from the response:

```java
@ApplicationScoped
@Named("thinkingCapture")
public class ThinkingCapture implements AiServiceResponseReceivedListener {

    @Override
    public void onEvent(AiServiceResponseReceivedEvent event) {
        String thinking = event.response().aiMessage().thinking();
        if (thinking != null && !thinking.isBlank()) {
            // log, store, forward, etc.
        }
    }
}
```

```java
@RegisterAIService(listenerNames = {"thinkingCapture"})
public interface MathAssistant {
    String solve(String problem);
}
```

This approach lets you reuse the same listener across multiple services, inject other CDI beans into it, and handle all event types -- not just thinking.

Both mechanisms can be combined on the same interface. Neither enables thinking on the model itself -- that is controlled by each model provider's configuration.
