# Miles of Smiles trip offers: LangChain4j agents under a Jakarta Agentic AI agent, on WildFly

A [Jakarta Agentic AI](https://jakarta.ee/specifications/agentic-ai/1.0/) agent whose action runs a sequence of LangChain4j agents. Start with [`wildfly-jakarta-agent`](../wildfly-jakarta-agent) if you are new to Jakarta Agentic AI: its agent asks the model itself, and its README explains what a Jakarta EE server needs.

## About

Each side does what it is made for:

- **Jakarta Agentic AI** runs the workflow that a CDI event starts: is the request worth an offer, prepare it, publish it.
- **LangChain4j** orchestrates the calls to the model, inside one phase of that workflow.

```
POST /offer -> TripRequest event -> TripOfferAgent             jakarta.ai.agent.Agent
                                      @Trigger  received
                                      @Decision worthAnOffer
                                      @Action   prepare -----> OfferPipeline      @RegisterSequenceAgent
                                                                 1. TripAnalyst   @RegisterSimpleAgent
                                                                 2. OfferWriter   @RegisterSimpleAgent
                                      @Outcome  publish
```

LangChain4j CDI makes `OfferPipeline` a bean, so the action takes it as a parameter:

```java
@Action
String prepare(TripRequest request, OfferPipeline pipeline) {
    return pipeline.prepare(request.trip());
}
```

`TripAnalyst` turns the words of the customer into requirements and `OfferWriter` writes the offer from them: the second agent reads the result of the first under its `outputKey`, `requirements`.

## Worth knowing

- **Two annotations are called `@Agent`.** `jakarta.ai.agent.Agent` goes on a class (`TripOfferAgent`), `dev.langchain4j.agentic.Agent` on a method (`TripAnalyst`, `OfferWriter`).
- **`langchain4j-agentic` is a dependency of the application.** LangChain4j CDI does not bring it.
- **The LangChain4j agents have their own settings.** Each names its chat model and has its own `@SystemMessage`. `@LlmSettings` and the conversation of the workflow belong to the `LargeLanguageModel` of the specification, which this example does not use.
- **They have their own exception too.** A failure reaches `OfferResource` as an `AgentInvocationException`, not as the `LLMException` of the specification, and the resource answers `503`.

The other direction exists as well: a Jakarta agent can be a step of a LangChain4j topology. See the [usage guide](../../docs/content/jakarta-agentic-ai.md).

## Running the example

You need Java 21+, Maven 3.9+, Ollama (or Docker/Podman), and the modules of this project in the local Maven repository: from the root of the project, `mvn clean install -DskipTests -pl '!examples/payara-car-booking'`.

```bash
./runexample-wildfly.sh
```

The script uses the Ollama that is already running or starts one, pulls the llama3.1 model if needed, builds the application, provisions a WildFly server in `target/server` and starts it. Then:

```bash
curl -s http://localhost:8080/offer -H 'Content-Type: text/plain' -d 'two weeks in Norway with two kids and a tent'
```

An empty trip gets a `400`: the decision stops the workflow before any LangChain4j agent runs. To use another model:

```bash
OLLAMA_MODEL=llama3.2:3b ./runexample-wildfly.sh -Ddev.langchain4j.cdi.plugin.chat-model.config.model-name=llama3.2:3b
```

## Configuration

`src/main/resources/META-INF/microprofile-config.properties` declares the bean `chat-model`:

```properties
dev.langchain4j.cdi.plugin.chat-model.class=dev.langchain4j.model.ollama.OllamaChatModel
dev.langchain4j.cdi.plugin.chat-model.config.model-name=llama3.1:latest
```

Both LangChain4j agents name it:

```java
@RegisterSimpleAgent(name = "tripAnalyst", chatModelName = "chat-model", outputKey = "requirements")
```

To give each step its own model, declare a second bean, `dev.langchain4j.cdi.plugin.<name>.*`, and name it in one of them.

## Tests

`mvn verify` needs no Ollama. `TripOfferIT` starts the provisioned server with Arquillian and `OllamaStub` answers in place of Ollama. The tests check that each LangChain4j agent sends one request, and that the second one contains the answer to the first.

The ports 8080 and 9990 of the server and 18434 of the stub must be free: stop the example before running the tests. Another port for the stub: `-Dollama.stub.port=...`.
