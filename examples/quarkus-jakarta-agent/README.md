# Miles of Smiles rental desk: a Jakarta Agentic AI agent on Quarkus

The smallest [Jakarta Agentic AI](https://jakarta.ee/specifications/agentic-ai/1.0/) agent, on Quarkus, with **langchain4j-cdi** as the implementation of the specification and a LangChain4j chat model behind it.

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

## Prerequisites

- Java 21+
- Maven 3.9+
- Ollama running locally (or Docker/Podman)

## Running the example

```bash
./runexample-quarkus.sh
```

The script uses the Ollama that is already running or starts one (locally or with Docker/Podman), pulls the llama3.1 model if needed, and starts Quarkus in dev mode. Then:

```bash
curl -s http://localhost:8090/advice -H 'Content-Type: text/plain' -d 'a week in the mountains with two kids'
```

Without Ollama the application answers `503`, with the reason.

To use a model Ollama already has, name it when starting: `mvn quarkus:dev -Ddev.langchain4j.cdi.plugin.chat-model.config.model-name=llama3.2:3b`.

## Configuration

`src/main/resources/application.properties` declares the chat model as a LangChain4j CDI bean:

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

`mvn test` needs no Ollama: the tests bring their own `LargeLanguageModel` bean (`CannedModel`), which takes the place of the one langchain4j-cdi provides.
