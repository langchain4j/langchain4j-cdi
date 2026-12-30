# LangChain4j CDI: Jakarta Agentic AI

An implementation of [Jakarta Agentic AI](https://jakarta.ee/specifications/agentic-ai/1.0/) 1.0.0 (the release candidate 1.0.0-RC1) on top of LangChain4j CDI: agents are CDI bean classes annotated with `jakarta.ai.agent.Agent`, and their `jakarta.ai.agent.LargeLanguageModel` sends its prompts to a LangChain4j `ChatModel` bean.

The usage guide is [docs/content/jakarta-agentic-ai.md](../docs/content/jakarta-agentic-ai.md).

## Modules

| Module | Content |
|---|---|
| `langchain4j-cdi-agentic-ai-core` | The workflow engine, the `@WorkflowScoped` context, the `LargeLanguageModel`, and what the application may use beyond the specification: `AgentRunner`, `@LlmSettings`, `@SubAgent` |
| `langchain4j-cdi-agentic-ai-portable-ext` | The portable CDI extension: WildFly, GlassFish, Liberty, Weld |
| `langchain4j-cdi-agentic-ai-build-compatible-ext` | The build-compatible extension for Quarkus and Helidon |
| `langchain4j-cdi-agentic-ai-tck` | Runs the TCK of the specification on Weld, and on WildFly with the profile `agentic-tck`. Not published |
| `langchain4j-cdi-agentic-ai-tck-quarkus` | Runs the TCK on Quarkus, only part of the build with the profile `agentic-tck`. Not published |

## Status

- The TCK `1.0.0-RC1` (from the Eclipse staging repository `agentic-ai-maven2-staging`) passes on Weld (embedded) and on WildFly 38: 99 tests run, none fails, none is skipped.
- The build-compatible extension passes the same TCK on Quarkus, and on Weld and WildFly (`-Dtck.implementation=langchain4j-cdi-agentic-ai-build-compatible-ext`), and has integration tests on Quarkus and Helidon (`langchain4j-cdi-integration-tests`). The TCK is not run on Helidon itself.
- The TCK exercises the `LargeLanguageModel` of this implementation: the runner sets up the model behind it as the TCK guide asks ("Setting up the model"), with `TckChatModel`.
- The specification can still change until 1.0. Since M1, `@HandleException` is renamed `@OnException`, `@Agent` is a stereotype whose default scope is `@WorkflowScoped`, and an invalid agent is a deployment error.

## Running the TCK

```bash
# Weld, embedded in the JVM of the tests
mvn verify -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck -am

# WildFly, which the build downloads, starts and stops, then Quarkus
mvn verify -Pagentic-tck -am \
    -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck,langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck-quarkus

# WildFly only
mvn verify -Pagentic-tck -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck -am

# Weld against the build-compatible extension (with -Pagentic-tck: WildFly)
mvn verify -pl langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-tck -am \
    -Dtck.implementation=langchain4j-cdi-agentic-ai-build-compatible-ext
```

The runner changes nothing of the tests. What it adds:

- `TckChatModel`, added to every test archive by `TckModelArchive`: the model the TCK guide asks for, the default `ChatModel` bean of the `LargeLanguageModel`. It fails on `[tck:fail]`, answers the earlier prompts of the workflow to `[tck:history]`, and the prompt itself otherwise.
- `EmbeddedContainerLifecycleMethods`: with a container embedded in the JVM of the tests, Arquillian skips the `@BeforeEach` methods and never runs them, and the TCK resets its trace recorder there.
- On WildFly, `ImplementationLibraries` puts the implementation, the API included, in `WEB-INF/lib` of every archive, the `@ShouldThrowException` ones included (Arquillian gives those to no archive processor). WildFly reports the location of those jars as `vfs:` URLs, which are no file system path: `SignatureTests` of the TCK reads the API through that URL (since 1.0.0-RC1; the snapshot of 2026-12-15 failed there with "jakarta.ai.agent.Agent was not loaded from a file system location").
- On WildFly, `ServerDeploymentExceptions` takes the place of the `DeploymentExceptionTransformer` of the adapter, which reports a refused deployment with the messages of the server only: it gives back the CDI `DeploymentException`.
- On Quarkus, nothing of its own: the module takes the runner above as a test jar, for `TckChatModel`, and the Arquillian adapter of Quarkus (`quarkus-arquillian`) builds and starts an application in the JVM of the tests for each archive, and runs the `@BeforeEach` methods itself. The adapters of WildFly and Quarkus cannot be on one class path, hence the second module.
