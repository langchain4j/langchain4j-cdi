# Miles of Smiles rental desk: a Jakarta Agentic AI agent on WildFly

The smallest [Jakarta Agentic AI](https://jakarta.ee/specifications/agentic-ai/1.0/) agent, on WildFly, with **langchain4j-cdi** as the implementation of the specification and a LangChain4j chat model behind it. It is the same agent as in [`quarkus-jakarta-agent`](../quarkus-jakarta-agent), packaged as a WAR.

## About

`RentalAdvisorAgent` is a class annotated with `jakarta.ai.agent.Agent`. Its methods are the phases of a workflow:

| Phase | Method | What it does |
|---|---|---|
| `@Trigger` | `received` | Starts the workflow when an `Inquiry` is fired as a CDI event |
| `@Decision` | `worthAsking` | Stops the workflow of an empty or overlong inquiry |
| `@Action` | `advise` | Asks the `LargeLanguageModel` which car to rent |
| `@Outcome` | `publish` | Leaves the advice where the REST resource finds it |

`AdviceResource` fires the event and answers with the advice. The workflow runs on the thread that fires the event.

The agent also carries `@LlmSettings`, which is what langchain4j-cdi adds to the specification: here, the chat model and the system message of the conversation. See the [usage guide](../../docs/content/jakarta-agentic-ai.md).

## What a Jakarta EE server needs

- **The portable extension.** The WAR depends on `langchain4j-cdi-agentic-ai-portable-ext`; Quarkus and Helidon use `langchain4j-cdi-agentic-ai-build-compatible-ext` instead. Never both.
- **The jars in the application.** They go to `WEB-INF/lib`, which is what Maven does with these dependencies, and not to a module shared by several applications.
- **A scope on the agent.** `WEB-INF/beans.xml` uses the discovery mode `annotated`, so only classes with a bean defining annotation are beans. `@Agent` is one since 1.0.0-RC1 (a stereotype), but a server may not know it as one, depending on where the API comes from: the agent declares `@WorkflowScoped`, so that it is discovered in any case.
- **No WildFly AI feature pack.** The server is plain WildFly with the layers `jaxrs-server` and `microprofile-config`.
- **JSON in your own resources.** The LangChain4j jars bring Jackson into `WEB-INF/lib`, and WildFly then uses Jackson instead of Jakarta JSON Binding for the REST resources of the application (it logs `WFLYRS0018`). This example only exchanges plain text; set `resteasy.preferJacksonOverJsonB` to `false` to keep JSON Binding.

## Prerequisites

- Java 21+
- Maven 3.9+
- Ollama running locally (or Docker/Podman)
- The modules of this project in the local Maven repository: from the root of the project, `mvn clean install -DskipTests -pl '!examples/payara-car-booking'`

## Running the example

```bash
./runexample-wildfly.sh
```

The script uses the Ollama that is already running or starts one (locally or with Docker/Podman), pulls the llama3.1 model if needed, builds the application, provisions a WildFly server in `target/server` with the application deployed, and starts it. Then:

```bash
curl -s http://localhost:8080/advice -H 'Content-Type: text/plain' -d 'a week in the mountains with two kids'
```

Without Ollama the application answers `503`, with the reason.

To use another model, name it twice, for the script that pulls it and for the application:

```bash
OLLAMA_MODEL=llama3.2:3b ./runexample-wildfly.sh -Ddev.langchain4j.cdi.plugin.chat-model.config.model-name=llama3.2:3b
```

The arguments of the script go to the server: the system property applies to every application of that server.

## Configuration

`src/main/resources/META-INF/microprofile-config.properties` declares the chat model as a LangChain4j CDI bean. In short:

```properties
dev.langchain4j.cdi.plugin.chat-model.class=dev.langchain4j.model.ollama.OllamaChatModel
dev.langchain4j.cdi.plugin.chat-model.config.base-url=http://localhost:11434
dev.langchain4j.cdi.plugin.chat-model.config.model-name=llama3.1:latest
```

`chat-model`, between `plugin.` and `.class`, is the name of the bean. The agent names the same bean:

```java
@LlmSettings(chatModelName = "chat-model", systemMessage = "...")
public class RentalAdvisorAgent {
```

An agent without `chatModelName` uses the model that `dev.langchain4j.cdi.agentic-ai.chat-model-name` names, or else the default `ChatModel` bean.

## Tests

`mvn verify` needs no Ollama. `RentalAdvisorIT` starts the provisioned server with Arquillian, with one system property that gives the address of Ollama: the one of `OllamaStub`, a small HTTP server of the tests that answers the chat requests in its place. The application is deployed as the build packaged it, so the tests go from the REST resource to the request the chat model sends, and check that request: the model of the configuration, the system message of `@LlmSettings`, and the prompt of the agent.

The ports 8080 and 9990 of the server and 18434 of the stub must be free: stop the example before running the tests. Another port for the stub: `-Dollama.stub.port=...`.
