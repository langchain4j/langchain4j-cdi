# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

LangChain4j CDI is a CDI (Contexts and Dependency Injection) extension that integrates the LangChain4j AI framework with Jakarta EE and Eclipse MicroProfile applications. It enables developers to inject AI services into CDI-managed beans with enterprise features like fault tolerance, telemetry, and external configuration.

## Build System

**CRITICAL: Use `mvn` command only** - Never use `./mvnw` or `mvnw` wrappers, as per user's global preferences.

**Java Version Requirements:**
- Runtime target: Java 17
- Build requirement: Java 21+ (some integration tests require Java 21+)

**Payara Exclusion:** Always exclude the Payara example module due to network connectivity issues:
```bash
-pl '!examples/payara-car-booking'
```

### Essential Build Commands

Build and compile (skip tests):
```bash
mvn clean install -DskipTests -pl '!examples/payara-car-booking'
```

Full build with tests:
```bash
mvn clean verify -pl '!examples/payara-car-booking'
```

Run unit tests only (exclude integration tests):
```bash
mvn test -pl '!examples/payara-car-booking,!langchain4j-cdi-integration-tests'
```

Run all tests including integration:
```bash
mvn test -pl '!examples/payara-car-booking'
```

Check and apply code formatting:
```bash
mvn spotless:check -pl '!examples/payara-car-booking'
mvn spotless:apply -pl '!examples/payara-car-booking'
```

## Module Architecture

### Core Modules

**langchain4j-cdi-core**: Foundation of the CDI integration
- `@RegisterAIService` stereotype annotation for declaring AI service interfaces
- `CommonAIServiceCreator` utility for building AI service proxies from CDI beans
- 11 per-topology agent stereotype annotations (`@RegisterSimpleAgent`, `@RegisterSequenceAgent`, `@RegisterLoopAgent`, `@RegisterParallelAgent`, `@RegisterParallelMapperAgent`, `@RegisterConditionalAgent`, `@RegisterSupervisorAgent`, `@RegisterPlannerAgent`, `@RegisterA2AAgent`, `@RegisterMcpClientAgent`, `@RegisterHumanInTheLoopAgent`), plus `@RegisterDecisionAgent` and `@RegisterRegistryAgent` (an agent taken already built from the LangChain4j `AgentsRegistry`)
- `CommonAgentCreator` utility for building agent proxies across all topologies
- `AgentTopologyType` enum defining available orchestration patterns
- `A2AAgentBuilder` SPI for pluggable A2A topology implementation (loaded via `ServiceLoader`)
- `LLMConfig` and `LLMConfigProvider` configuration API and SPI
- `CommonLLMPluginCreator` for creating LangChain4j components via reflection
- `ExpressionResolver` SPI for pluggable annotation attribute expression resolution

**langchain4j-cdi-portable-ext**: Portable CDI extension for runtime service registration
- Works with traditional Jakarta EE servers (WildFly, GlassFish, Liberty, Payara)
- `LangChain4JAIServicePortableExtension` processes `@RegisterAIService` annotations
- `LangChain4JPluginsPortableExtension` handles plugin bean registration

**langchain4j-cdi-build-compatible-ext**: Build-time CDI extension
- For ahead-of-time compilation frameworks (Quarkus, Helidon)
- Static analysis and bean registration at build time

**langchain4j-cdi-el**: Jakarta EL expression resolver
- Resolves `#{...}` expressions in annotation string attributes at runtime
- Uses `jakarta.el.ELProcessor`; wires CDI bean resolution when CDI is active
- Discovered automatically via `ServiceLoader` when on the classpath
- Requires a Jakarta EL implementation at runtime (e.g. `org.glassfish.expressly:expressly`)

**langchain4j-cdi-a2a**: A2A (Agent-to-Agent) topology CDI wiring
- Implements the `A2AAgentBuilder` SPI from `langchain4j-cdi-core`
- Loaded via `ServiceLoader` when A2A topology is used — optional module
- Wires `a2aServerUrl`, `outputKey`, `async`, and `agentListenerName` for A2A agents
- Requires `langchain4j-agentic-a2a` on the classpath for the A2A protocol implementation

### MCP Server Module (langchain4j-cdi-mcp)

A self-contained sub-tree that turns CDI beans into a **Model Context Protocol (MCP) server** (the inverse direction from `@RegisterMcpClientAgent`, which consumes external MCP servers). It exposes annotated bean methods as MCP **tools**, **prompts**, and **resources** over JSON-RPC 2.0 / Streamable HTTP at the `/mcp` endpoint. Built on the [MCP Java](https://github.com/mcp-java) project (`java-mcp-annotations`).

**Versioning note:** This module tree uses a **separate groupId (`dev.langchain4j.cdi.mcp`) and version (independent of the main project version)** — do not assume it tracks the root POM version.

- **langchain4j-cdi-mcp-server**: Core runtime — `McpEndpoint` (JAX-RS `/mcp` resource), tool/prompt/resource registries, `JsonSchemaGenerator` (Java signatures → JSON Schema), `McpSessionManager` (sessions, 30-min default expiry), `McpNotificationBroadcaster` (SSE notifications). The `transport` package implements MCP capabilities: progress, cancellation, roots, sampling, elicitation, resource subscriptions.
- **Dual-era protocol support**: the same `/mcp` endpoint serves MCP `2025-03-26` (legacy: `initialize`, `Mcp-Session-Id`, GET SSE) and `2026-07-28` (modern: per-request `_meta`, `server/discover`, `subscriptions/listen`, MRTR). `McpEndpoint` routes each request via `McpEraDetector` to `McpLegacyProtocolHandler` or `McpModernProtocolHandler`; business logic lives in `McpFeatureService`. `subscriptions/listen` is routed by the `Mcp-Method` header to an `SseEventSink`-based resource method (legacy `GET` stream too); request-scoped SSE uses `StreamingOutput`. Client interactions (elicitation/sampling/roots) go through `McpClientRequester` (legacy blocking request, modern `REPLAY` re-execution with AES-256-GCM-encrypted `requestState`, or `CONTINUATION`), selected by `McpServerConfig.mrtrMode`.
- **langchain4j-cdi-mcp-portable-ext**: Discovers `@Tool`/`@Prompt`/`@Resource` beans at deployment time (WildFly, Payara, GlassFish, Liberty)
- **langchain4j-cdi-mcp-build-compatible-ext**: Discovers them at build time (Quarkus, Helidon)
- **Reflection-free invocation (optional)**: `langchain4j-cdi-mcp-server` defines a container-agnostic invocation SPI (`McpMethodInvoker`/`McpInvokerProvider`, CDI 4.0.1, no `jakarta.enterprise.invoke` import) that `McpBeanInvoker` consults before falling back to `Method.invoke`. The optional `langchain4j-cdi-mcp-invoker-cdi41` module implements it with the CDI 4.1 invoker API (verified on Quarkus/ArC only) — **CDI 4.1 is a hard prerequisite**: adding it to a CDI 4.0 host (e.g. Helidon, which ships Weld 5.1.6) breaks the deployment rather than degrading gracefully.
- **MRTR server-chosen input keys (SEP-2322)**: `ElicitationRequest.Builder.setKey`/`SamplingRequest.Builder.setKey`/`Roots.listAndAwait(String key)` let a tool publish a client interaction under a key of its choosing (e.g. `user_name`) instead of the default call-order `input-N`; see `langchain4j-cdi-mcp/README.md`, "Choosing the input-request key".
- **MRTR batch interactions (SEP-2322)**: `McpInteractions` (injected like `Elicitation`/`Sampling`/`Roots`) lets a tool declare several client interactions as one `Batch` and await all of their answers together, so a stateless (REPLAY) client sees every missing request in one `input_required` result instead of one round trip per interaction; `CONTINUATION` parks until all are answered, legacy issues them one after another. See `langchain4j-cdi-mcp/README.md`, "Batching several interactions in one round".
- **langchain4j-cdi-mcp-integration-tests**: `...-common` (shared test beans/helpers), plus Quarkus, Helidon, WildFly, and OpenLiberty (Arquillian) suites
- **langchain4j-cdi-mcp-example-helidon**: Standalone usage example

Annotation API is from `org.mcpjava.server.*` (`org.mcpjava.server.tools.Tool`/`ToolArg`, `org.mcpjava.server.prompts.Prompt`/`PromptArg`, `org.mcpjava.server.resources.Resource`). Methods may also take framework types as parameters — `McpLog`, `McpConnection`, `Roots`, `Sampling`, `Elicitation` from `dev.langchain4j.cdi.mcp.server.api`, plus `org.mcpjava.server.progress.Progress` and `org.mcpjava.server.Cancellation` — these are injected at invocation time and excluded from the generated JSON Schema. See `langchain4j-cdi-mcp/README.md` for the full usage guide.

### Jakarta Agentic AI Module (langchain4j-cdi-agentic-ai)

A sub-tree that implements [Jakarta Agentic AI](https://jakarta.ee/specifications/agentic-ai/1.0/) **1.0.0-RC1** (the first release candidate, from the Eclipse staging repository `https://repo.eclipse.org/repository/agentic-ai-maven2-staging/`, declared in the root POM; `jakarta.ai.agent`: `@Agent` classes whose `@Trigger`/`@Decision`/`@Action`/`@Outcome`/`@OnException` methods are the phases of a workflow started by a CDI event, `@WorkflowScoped`, `LargeLanguageModel`) with LangChain4j as the model provider. Same groupId and version as the main project. Usage guide: `docs/content/jakarta-agentic-ai.md`.

**Naming trap:** `jakarta.ai.agent.Agent` (on a class) is not `dev.langchain4j.agentic.Agent` (on a method).

- **langchain4j-cdi-agentic-ai-core**: shared by both extensions. The public package `dev.langchain4j.cdi.agenticai` holds `AgentRunner` (run an agent from code, `run(Class, Object)` returning a `WorkflowState`), `WorkflowState`, `WorkflowFailedException`, `@LlmSettings` and `@SubAgent`. The packages `metadata` (`AgentMetadataReader`, `MethodDeclarationOrder`, which reads the declaration order of methods from the class file), `workflow` (`WorkflowEngine`, `WorkflowContext`, `ParameterResolver`, `PhaseInvoker`, `JakartaAgentSubAgentProvider`) and `llm` (`LangChain4jLargeLanguageModel`, `PromptRenderer`) are exported to the two extension modules only.
- **langchain4j-cdi-agentic-ai-portable-ext**: `AgenticAiPortableExtension`. Gives an agent `@WorkflowScoped` and its bean name when it has none, strips `@Observes` from the trigger and registers its own observer (`TriggerObserver`) that runs the workflow, reports invalid agents as deployment problems, registers the `@WorkflowScoped` context, the `AgentRunner` bean and, unless the application has an unqualified one, the `LargeLanguageModel` bean.
- **langchain4j-cdi-agentic-ai-build-compatible-ext**: `AgenticAiBuildCompatibleExtension`, for Quarkus and Helidon. Same behaviour with the build-compatible phases: `@Enhancement` gives the scope and the name and strips `@Observes`, `@Registration` records the enabled agent beans and an application `LargeLanguageModel`, `@Synthesis` registers one synthetic observer per agent (`AgentTriggerObserver`), the `AgentRunner` bean (`AgentRunnerCreator`) and the `LargeLanguageModel` bean (`LargeLanguageModelCreator`). The `WorkflowEngine` is created when the application starts (a synthetic `Startup` observer) and reads the agents again from their classes, passed as synthesis parameters (`WorkflowEngine.register(Class)`); an agent that cannot be registered then stops the start. Integration tests: `QuarkusJakartaAgentIntegrationTest`, `HelidonJakartaAgentIntegrationTest`.
- **langchain4j-cdi-agentic-ai-tck**: runs the TCK jar (1.0.0-RC1: 99 tests, none skipped) against the portable extension, or against the build-compatible one with `-Dtck.implementation=langchain4j-cdi-agentic-ai-build-compatible-ext`, on Weld embedded (default) and on a managed WildFly (`-Pagentic-tck`). Never published (`unpublished` profile of the aggregator). It changes no test: `TckChatModel` (added to every archive by `TckModelArchive`) is the model the TCK guide asks for behind the `LargeLanguageModel` (`[tck:fail]`, `[tck:history]`, echo); `EmbeddedContainerLifecycleMethods` runs `@BeforeEach` with an embedded container (Arquillian skips it). On WildFly `ImplementationLibraries` adds the implementation, the API included, to `WEB-INF/lib` of every archive, `@ShouldThrowException` ones included (a `BeforeDeploy` observer: archive processors skip them); `ServerDeploymentExceptions` replaces the adapter's `DeploymentExceptionTransformer` to give back the CDI `DeploymentException`. WildFly serves those jars under `vfs:` URLs, which `SignatureTests` reads through the URL since TCK 1.0.0-RC1.
- **langchain4j-cdi-agentic-ai-tck-quarkus**: the same TCK on Quarkus (ArC), against the build-compatible extension, through `quarkus-arquillian`. Only in the build with `-Pagentic-tck`, which also switches the module above to WildFly. The default build runs the TCK on Weld only; the CI job `agentic-tck` of `build.yml` runs the profile. It has no code: it takes `TckChatModel` and `TckModelArchive` from the test jar of the module above, without its dependencies (they bring the portable extension). Do not run two builds of the TCK module at once: the WildFly one deletes and refills `target/implementation-libs`.

Design rules worth knowing before changing it:

- The engine throws `WorkflowFailedException`; the observer turns it into `ObserverException` with the phase's exception as cause (`WorkflowEngine.observerException`), which the TCK asserts. Weld wraps what a build-compatible synthetic observer throws and ArC does not: `AgentTriggerObserver` asks `ObserverExceptionProbe` (an observer that always fails, fired once per engine) and throws the raw failure or the `ObserverException` accordingly.
- Phases are invoked reflectively on the contextual instance (so interceptors apply), never on a client proxy.
- A `@Trigger` method with several parameters that can be the event needs `@Observes`: the container is not asked which parameter is a bean, since beans added by extensions are not known when agents are read.
- `WorkflowContext` keeps its runs in static per-thread state (a build-compatible extension registers the context by class): the jars belong in the application (`WEB-INF/lib`), not in a module shared by several applications.
- `LargeLanguageModel` queries of one workflow share one `ChatMemory` held by the run; an agent with `@LlmSettings` gets its own internal AI service (built from `AiServiceSettings` and the `applyRetrieval`/`applyGuardrails`/`registerNamedListeners` helpers of `CommonAIServiceCreator`), others share a default one.
- A Jakarta agent named in the `subAgentNames` of a topology is run through the `SubAgentExecutorProvider` SPI of `langchain4j-cdi-core` (`dev.langchain4j.cdi.agent.spi`, loaded with `ServiceLoader` by `CommonAgentCreator.toAgentExecutor`), implemented by `JakartaAgentSubAgentProvider`.
- `@Agent` is a stereotype with `@WorkflowScoped` since RC1, but ArC does not know it as one (the API jar has no Jandex index): an agent without a scope on its class is then not a bean, and is ignored with only a warning. `AgenticAiBuildCompatibleExtension.prepareAgent` therefore does not count the scope `@Agent` gives and adds `@WorkflowScoped` to the class. Weld hides a regression here, since it reads the stereotype: `anAgentWithoutScopeIsGivenOneOfItsOwn` checks the annotations of the class, and the agents of the Quarkus module (`OrderAgent`, `LaterAgent`, `ToolingAgent`) must stay without scope.
- Agents that are session beans are rejected.
- `ParameterValidation` asks the container's `Validator` bean for each call. Where the bean fails when it is asked, for another reason than a `ValidationException`, what it gave last validates, and before it gave anything a factory of its own (default configuration, one WARNING): the bean of Open Liberty resolves its validator from the component metadata of the thread and throws a `NullPointerException` on the thread of an asynchronous observer when the server lacks `concurrent-3.0`. A bean that cannot be taken (ambiguous, failing producer) fails the call; validation is off only without a bean and without a provider. Without `concurrent-3.0` Open Liberty's own method validation still fails on such a thread for a phase that declares a constraint; the test server has the feature, so that case was checked by hand only.
- On Payara (measured on Payara 6; GlassFish shares that Weld integration and was not tested) the `BeanManager` and the `Instance` an extension is given belong to the archive of the extension and do not see the beans of `WEB-INF/classes`; `CDI.current()` does. `ApplicationBeans` (`langchain4j-cdi-agentic-ai-core`, package `workflow`) gives the container of the calling thread, and it is asked first, what the extension was given second: by `ApplicationLookup` (the lookup of the facade: tools, guardrails, named beans), `ParameterResolver` (phase parameters, `Instance` ones included) and `ParameterValidation`. Payara chooses the archive from the class that calls `CDI.current()`: the `langchain4j-cdi-agentic-ai-core` jar must not become a bean archive (no `beans.xml`, no bean class) and the call must stay in `ApplicationBeans`. The portable extension checks qualified phase parameters at deployment against the beans `ProcessBean` announced too (`isAnnounced`), or Payara refuses a valid agent. Without all this a tool named by its class was silently created with `new`.
- ArC removes beans nothing injects, and the engine looks beans up: the build-compatible extension names its own synthetic beans and, in a second `@Enhancement` (`keepLookedUpBeans`, like the core extension does for tools), the tool and guardrail classes of `@LlmSettings` and the bean classes phases take as parameters, and in `keepModels` the bean classes that are a `LargeLanguageModel` or a `ChatModel` (a class that already has a name, also from a stereotype, is left alone). A bean taken through an interface, or a model made by a producer, needs `@Unremovable`; `ParameterResolver` and the facade say so in their error on Quarkus.
- The two extensions are exclusive. A class being loadable does not mean its extension is active (Weld SE with discovery disabled does not load portable extensions from `META-INF/services`), so the build-compatible extension does not try to step aside: the portable extension fails the deployment (`AfterDeploymentValidation`) when it sees the `AgentRunner` bean of the other one, by its name (`WorkflowEngine.AGENT_RUNNER_BEAN_NAME`).
- The build-compatible extension drops the beans another bean `@Specializes` (the container still shows them at `@Registration`) and never adds `@Named` to a specializing agent.

### MicroProfile Integration Modules (langchain4j-cdi-mp)

**langchain4j-cdi-config**: MicroProfile Config integration
- External configuration via `microprofile-config.properties`
- Property-based configuration for chat models, embedding models, memory, etc.
- Pattern: `langchain4j.<component>.<name>.<property>`

**langchain4j-cdi-fault-tolerance**: MicroProfile Fault Tolerance integration
- `@Retry`, `@Timeout`, `@CircuitBreaker`, `@Fallback` support on AI service methods
- Resilient AI service calls with automatic retries and fallback mechanisms

**langchain4j-cdi-telemetry**: MicroProfile Telemetry integration
- OpenTelemetry-based observability for AI service calls
- Automatic metrics for request/response times, success/failure rates, token usage

## Key Extension Points

### Registering AI Services

AI services are declared using the `@RegisterAIService` annotation:

```java
@RegisterAIService(
    chatModelName = "#default",           // or specific bean name
    toolProviderName = "myTools",          // or use tools = { MyTool.class }
    chatMemoryName = "chat-memory",
    contentRetrieverName = "retriever"     // mutually exclusive with retrievalAugmentorName
)
public interface ChatAiService {
    String chat(String userMessage);
}
```

**Name Resolution:**
- `"#default"` = use the default CDI bean of that type
- Empty/blank = ignore this dependency
- Specific name = use the named bean
- `"${property.key}"` = resolved via MicroProfile Config (requires `langchain4j-cdi-config`)
- `"#{el.expression}"` = evaluated as Jakarta EL (requires `langchain4j-cdi-el`)

Resolution is performed by the `ExpressionResolver` SPI (`dev.langchain4j.cdi.spi.ExpressionResolver`) in `CdiLookupHelper.resolveExpression()`. Implementations are discovered via `ServiceLoader` and applied as a pipeline.

**Component Priority:**
- `RetrievalAugmentor` takes precedence over `ContentRetriever`
- `ToolProvider` is preferred over the `tools` array

**Tool error handlers:** `toolArgumentsErrorHandlerName` / `toolExecutionErrorHandlerName` (on `@RegisterAIService` and `@RegisterSimpleAgent`) name `ToolArgumentsErrorHandler` / `ToolExecutionErrorHandler` beans. When the service has tools and one is blank, `ToolErrorHandlers` installs the LangChain4j recommended handler (`sendExceptionMessageToLlm()` for arguments, `failInvocationUnlessVisibleToLlm()` for execution) and logs it at `INFO`.

**Tool loop:** `@RegisterAIService` and `@RegisterSimpleAgent` also take `maxToolCallingRoundTrips` (`-1` keeps the LangChain4j default), `executeToolsConcurrently` and `toolExecutorName` (an `Executor` bean; setting it enables concurrent execution). `ToolLoopSettings` resolves them, as part of `AiServiceSettings`. It rejects a `maxToolCallingRoundTrips` that is neither `-1` nor positive (LangChain4j never stops the loop below `-1`); an unresolvable executor is ignored with a warning, and `executeToolsConcurrently` then applies as declared.

**Tool guardrails (LangChain4j 1.25.0):** `@RegisterAIService` and `@RegisterSimpleAgent` take `toolInputGuardrails` / `toolInputGuardrailNames`, `toolOutputGuardrails` / `toolOutputGuardrailNames` (by class or by bean name, classes win with a warning, like `inputGuardrails`) and `toolInputGuardrailsConfigName` / `toolOutputGuardrailsConfigName`. `AiServiceSettings` resolves and applies them, for every tool of the service. Guardrails declared with `@ToolInputGuardrails` / `@ToolOutputGuardrails` on a tool are created by LangChain4j through `CdiClassInstanceFactory`, so they are CDI beans too (on Quarkus they must be `@Named` or `@Unremovable`, or ArC removes them).

**Other builder settings named as beans:** `@RegisterSimpleAgent` also takes `toolProviderNames`, `toolSearchStrategyName`, `hallucinatedToolNameStrategyName`, `inputGuardrailsConfigName`, `outputGuardrailsConfigName`, `systemMessageTransformerName` and `contextName` (`@Agent` method only); the 7 composed topologies take `defaultMemoryIdSupplierName` (set through `AbstractServiceBuilder`, which the builder interfaces do not expose); Parallel and ParallelMapper `executorName`; Supervisor `requestGeneratorName`; Decision `requestParametersName`; A2A `streamingClientListenerName`. All the Simple ones but `contextName` are on `@RegisterAIService` too; `AiServiceSettings` resolves them for both, with the tools, the tool error handlers and the tool loop (through a builder with one setter per attribute), and applies them through its `Target` interface: one implementation for the `AiServices` builder, one in `CommonAgentCreator` for the `AgentBuilder` of an `@Agent` method. `ComposedAgentSettings` holds the attributes common to the 7 composed topologies (name, output key, sub-agents, hooks, `compensateOnError`, activation condition, memory id supplier), which `applyComposedSettings` applies to any of their builders, the supervisor's included. `CdiLookupHelper.resolveNamed` resolves such beans, and the activation conditions, like `resolveByRawType` (by type, then by name checked against the raw type), `"#default"` by raw type (so a bean of a parameterized type must be named), and logs a warning, under its own logger, when one is missing or of the wrong type. The A2A beans (`clientCustomizerName`, `agentCardHeadersName`, `streamingClientListenerName`) are the exception: creation fails when one cannot be resolved.

### Registering Agents

Agents are declared using one of 11 per-topology stereotype annotations. Each annotation shares a common set of attributes and may include topology-specific and hook attributes.

**Common attributes (all 11 topologies):**

| Attribute | Type | Default | Description |
|-----------|------|---------|-------------|
| `scope` | `Class<? extends Annotation>` | `ApplicationScoped.class` | CDI scope |
| `name` | `String` | `""` | Agent name |
| `description` | `String` | `""` | Agent description |
| `outputKey` | `String` | `""` | Key for storing output in `AgenticScope` |
| `typedOutputKey` | `Class<? extends TypedKey<?>>` | `Agent.NoTypedKey.class` | Type-safe output key (takes precedence over `outputKey`) |
| `optional` | `boolean` | `false` | Skip silently when arguments are missing |
| `summarizedContext` | `String[]` | `{}` | Agent names whose context to summarize and inject into the prompt. Used only by a Simple agent with an `@Agent` method; deprecated on the other topologies, where it is ignored with a warning |
| `agentListenerName` | `String` | `""` | CDI bean name of an `AgentListener` |

Note: `async` is available on Simple, A2A, MCP, and HITL topologies only. `activationConditionName` / `activationConditionDescription` (a `Predicate<AgenticScope>` bean deciding whether the agent runs as a sub-agent; takes precedence over an `@ActivationCondition` helper method) are available on every topology except Registry.

**Hook/callback attributes and topology availability:**

| Attribute | Bean type | Topologies |
|-----------|-----------|------------|
| `errorHandlerName` | `Function<ErrorContext, ErrorRecoveryResult>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `outputProviderName` | `Function<AgenticScope, Object>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |
| `beforeCallName` | `Consumer<AgenticScope>` | Sequence, Loop, Parallel, ParallelMapper, Conditional, Planner, Supervisor |

These hooks resolve CDI beans by name. Due to Java type erasure on generics, beans are resolved as `Object` and cast — the bean must implement the correct functional interface. A warning is logged if the resolved bean has the wrong type.

Topologies missing an attribute lack `output()` or `beforeCall()` on their framework builder (`AgentBuilder`, `A2AAgentBuilder`, `McpService`, `HumanInTheLoop`). TODO comments in `CommonAgentCreator` track these gaps for future framework releases.

**Agentic scope and CDI scope:** a composed agent whose `scope` is not `@ApplicationScoped`, `@Singleton` or `@Dependent` keeps one `AgenticScope` per bean instance: `InstanceAgenticScope` gives the instance a generated memory id (through `defaultMemoryIdSupplier`, unless `defaultMemoryIdSupplierName` is set), and `CommonAgentCreator.destroy`, called by `LangChain4JAIAgentBean.destroy` and `AIAgentDisposer`, deletes the ID owned by that instance, even if its agentic scope was evicted earlier. LangChain4j keeps the position of a workflow in its agentic scope, so the calls that use the generated id run one at a time (`OwnedMemoryId.callAlone`, resumptions of a suspended call included); calls with an application id, and an agent run as a sub-agent, on the scope of its caller, take no lock. `deleteAgenticScope` of LangChain4j skips the chat memories of the sub-agents, since `tryBuildExecutor` gives it agent beans as non-AI agents: the proxy of every composed agent (`InstanceAgenticScope.agentFactory`, set as `agentInstanceFactory`) clears them too, for any memory id, whether the application or `destroy` asks for it. A sub-agent may be destroyed before its caller (ArC does it for two `@RequestScoped` agents), so the memories created under a generated id are also tracked there (`InstanceAgenticScope.bound` wraps the `ChatMemoryProvider`) and cleared with the caller, never with the sub-agent. In a passivating scope, `LangChain4JAIAgentBean`, like `LangChain4JAIServiceBean` and `LangChain4JDecisionServiceBean`, gives the container a `PassivableInstance` proxy: what LangChain4j creates is not serializable, and WildFly drops the whole session when one object of it cannot be written. Only a key is serialized; the object stays in the static `PassivableInstance.LIVE` until `destroy`, and is created again, empty, where the key is unknown (restart, failover), never inside an operation of that map: creating an agent can activate its sub-agents. All the copies of a reference read in one JVM are one handler (`readResolve`, the weak map `REFERENCES`), so they share the object and the destroyed flag: a copy first called after `destroy` fails instead of registering an object nothing would release. The reference also carries a `Version`, which changes each time the object is created again: a server that finds in `LIVE` an object older than the reference of the session, which was used on another server since, destroys it and creates a new one. The three beans share `LangChain4JBean`: the object is created with a `CreationalContext` of its own, kept in its `Target` and released by `destroy`. Neither the build-compatible extension nor `LangChain4JPluginsPortableExtension` does this: a `@SessionScoped` plugin bean still loses the session. A `@MemoryId` parameter wins, and what is kept under an application id is never deleted.

**Helper beans:** `helperNames` (Simple, Sequence, Loop, Parallel, ParallelMapper, Conditional, Supervisor, Planner, Decision) names CDI beans passed to LangChain4j as *helper objects*: their instance methods carry the declarative helper annotations (`@Output`, `@ExitCondition`, `@ErrorHandler`, `@BeforeCall`, `@ChatModelSupplier`, ...). Simple `@Agent` agents get them through `AgentConfigurator.helperObjectsResolver`; composed topologies through `AbstractServiceBuilder.helperObjects` on the builder the `AgenticServices` factory methods return (so the registered `WorkflowAgentsBuilder` is honoured), applied by `withHelpers` right after the builder is created. Since LangChain4j 1.25.0 an annotation can have a single helper (a static interface method plus a helper bean method with the same annotation fails), except repeatable ones like `@ActivationCondition`.

**Example — sequence agent with error handler and pre-execution hook:**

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

**Agent proxy creation:**

`CommonAgentCreator` uses three proxy creation mechanisms:
- **`cdiAgentInstanceFactory`**: For `@Agent`-annotated simple agents — passed as the 3rd argument to `AgentConfigurator`, delegates to `AgentBuilder.interfacesToImplement()` to include all framework-required interfaces, plus `AgenticScopeAccess`
- **`AgentUtil.buildAgent`**: For non-`@Agent` simple agents and `wrapWithAgenticScope` — delegates proxy creation to the LangChain4j framework (since 1.17), which handles the standard interface set internally
- **`createAgentProxy`**: Used only for HITL agents — creates JDK proxies with `[userInterface, InternalAgent, AgenticScopeOwner, AgenticScopeAccess, HumanInTheLoopHolder]`. This remains a local method because `AgentUtil.buildAgent` does not accept extra interfaces, and HITL agents need the `HumanInTheLoopHolder` marker so that `toAgentExecutor` can retrieve the underlying `HumanInTheLoop` spec

All mechanisms ensure agent proxies implement `AgenticScopeAccess`.

### Configuration-Based Plugin Creation

Components can be created from configuration properties:

```properties
dev.langchain4j.cdi.plugin.<bean-name>.class=fully.qualified.ClassName
dev.langchain4j.cdi.plugin.<bean-name>.scope=jakarta.enterprise.context.ApplicationScoped
dev.langchain4j.cdi.plugin.<bean-name>.config.<property>=value
```

**Special lookup values:**
- `lookup:@default` = select default CDI bean
- `lookup:@all` = all beans of this type as a list
- `lookup:<name>` = named bean

The creator uses reflection to invoke the builder pattern (static `builder()` method + inner `*Builder` class).

## Testing

### Test Organization

**langchain4j-cdi-integration-tests-common**: Shared test resources and utilities
- Package `agentsuite`: the Jakarta Agentic AI scenarios every runtime runs. Small agents (one behaviour each, an own nested `Request` event carrying the id its `AgentJournal` entries are kept under), `SuiteChatModel` (a scripted model, the plugin bean `agent-suite-model`, whose answer says what it was sent), `AgentSuiteRestService` and `AgentSuiteTestHelper` (one static check per scenario). The per-runtime classes only call the helper: `QuarkusAgentSuiteIntegrationTest`, `HelidonAgentSuiteIntegrationTest`, `AgentSuiteArquillianTest` (WildFly, inherited for OpenLiberty and Payara; its archive comes from `AgentSuiteArchive`). `AgentSuiteTestHelper.everyScenarioIsATestOf` fails a runtime class that misses a scenario. A new scenario is an agent, a `case` in the REST service, a helper method and one line in each of the three test classes. Agents declare `@WorkflowScoped`: the archive is discovered in `annotated` mode. What needs Jakarta Validation (`ValidatedAgent`, `AsyncValidatedAgent` in a deployment of its own) lives in the WildFly module, since the Quarkus and Helidon test applications have no provider
- Package `agentscope`: the agentic scopes and chat memories of agents in different CDI scopes, same organisation (`AgentScopeRestService`, `AgentScopeTestHelper`, one line per scenario in `QuarkusAgentScopeIntegrationTest`, `HelidonAgentScopeIntegrationTest` and `AgentScopeArquillianTest`). `/agent-scope/state` gives the live agentic scopes and messages, which must be back to `0,0` after each scenario. The `@SessionScoped` ones need servlet sessions and live in the WildFly module. `SessionPassivationArquillianTest` (WildFly only) passivates a session with `max-active-sessions`; its archive must stay `testable = false`, since the web fragment of Arquillian disables `<distributable/>`. It deploys the application itself (`managed = false`), one test deploying it twice

**langchain4j-cdi-integration-tests-quarkus**: Quarkus-specific integration tests
- Fast feedback with Quarkus dev mode
- Build-compatible extension validation

**langchain4j-cdi-integration-tests-jakartaee**: Jakarta EE server tests
- Tests for WildFly, GlassFish, Liberty, Payara
- Portable extension validation
- Uses Cargo Maven plugin for server management

**langchain4j-cdi-integration-tests-helidon**: Helidon framework tests

### Running Specific Test Modules

Run Quarkus integration tests:
```bash
mvn test -pl langchain4j-cdi-integration-tests/langchain4j-cdi-integration-tests-quarkus
```

Run Jakarta EE integration tests (note: longer execution time due to server startup):
```bash
mvn test -pl langchain4j-cdi-integration-tests/langchain4j-cdi-integration-tests-jakartaee
```

## Examples

All examples demonstrate a car booking application with chat, fraud detection, and function calling.

**Recommended for Development:** `examples/quarkus-car-booking`
- Fastest startup (~10 seconds)
- Dev mode support with live reload
- Best for rapid iteration

**Other Examples:**
- `examples/helidon-car-booking` and `examples/helidon-car-booking-portable-ext`
- `examples/glassfish-car-booking`
- `examples/wildfly-car-booking`
- `examples/liberty-car-booking` and `examples/liberty-car-booking-mcp`
- `examples/car-booking-mcp` (MCP server demo)
- `examples/quarkus-jakarta-agent` (a Jakarta Agentic AI agent on Quarkus; its tests need no Ollama)
- `examples/wildfly-jakarta-agent` (the same agent as a WAR on WildFly, with the portable extension; `RentalAdvisorIT` runs at `verify` on the provisioned server, without Ollama)
- `examples/wildfly-jakarta-agent-pipeline` (a Jakarta agent on WildFly whose action runs a LangChain4j `@RegisterSequenceAgent` of two `@RegisterSimpleAgent`; `TripOfferIT` runs at `verify`, without Ollama)
- `examples/payara-car-booking` (currently broken - always exclude)

### Running Examples

1. Install all core modules first:
```bash
mvn clean install -DskipTests -pl '!examples/payara-car-booking'
```

2. Navigate to example directory and run:
```bash
cd examples/quarkus-car-booking
mvn quarkus:dev
```

3. Without Ollama, endpoints return connection errors (expected behavior)

4. With Ollama, use the provided setup scripts in the examples directory

## Code Quality

**Formatter:** Palantir Java Format (via Spotless)
- Style: PALANTIR
- Includes Javadoc formatting
- POM files are sorted with 4-space indentation

**Pre-commit Checks:**
```bash
mvn spotless:check verify -pl '!examples/payara-car-booking'
```

**Auto-fix Formatting:**
```bash
mvn spotless:apply -pl '!examples/payara-car-booking'
```

## Contributing Workflow

1. Build and test current state
2. Make changes in the appropriate module
3. Add unit tests in the same module
4. Add integration tests if the change affects runtime behavior
5. Format code: `mvn spotless:apply`
6. Validate: `mvn spotless:check verify -pl '!examples/payara-car-booking'`
7. Test with at least the Quarkus example application

**Backward Compatibility:** Required - use `@Deprecated` instead of removing fields/methods

**Avoid:**
- Lombok in new code (remove from old code if possible)
- New dependencies (check with `mvn dependency:analyze`)
- Breaking changes

## Common Patterns

### AI Service Creation Flow

1. `@RegisterAIService` annotated interface is detected by extension
2. Extension processes annotation metadata at startup (portable) or build time (build-compatible)
3. `CommonAIServiceCreator.create()` resolves CDI beans for each component
4. LangChain4j `AiServices.builder()` is populated with resolved components
5. Proxy implementation is created and registered as a CDI bean
6. Service is injected into application beans

### Configuration Loading

1. `LLMConfigProvider` SPI implementations scan for configuration sources
2. Properties matching `dev.langchain4j.plugin.*` or `langchain4j.*` are collected
3. `CommonLLMPluginCreator` uses reflection to instantiate builders
4. Builder methods are invoked with property values (type conversion handled)
5. Special `lookup:*` values trigger CDI bean resolution
6. Built instances are registered as CDI beans

## Troubleshooting

**Java Version Mismatch:** Ensure Java 21+ for builds, even though runtime target is Java 17

**Spotless Failures:** Run `mvn spotless:apply` before committing

**Payara Build Failures:** Always use `-pl '!examples/payara-car-booking'`

**Integration Test Timeouts:** Jakarta EE tests take longer due to server startup (30+ seconds per server)

**Missing Dependencies:** Run `mvn clean install` from repository root before working with examples
