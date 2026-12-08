# Miles of Smiles - Open Liberty MCP Example

A demonstration of an AI-powered car rental assistant using **langchain4j-cdi** on Open Liberty with **MCP (Model Context Protocol)** support.

## About

This example is based on a simplified car booking application inspired from the [Java meets AI](https://www.youtube.com/watch?v=BD1MSLbs9KE) talk from [Lize Raes](https://www.linkedin.com/in/lize-raes-a8a34110/) at Devoxx Belgium 2023. The car booking company is called "Miles of Smiles" and the application exposes two AI services:

- A **chat service** to freely discuss with a customer assistant (with RAG support)
- A **fraud service** to determine if a customer is a fraudster

This example additionally demonstrates MCP (Model Context Protocol) integration.

## Prerequisites

- Java 17+
- Maven 3.9+
- Ollama running locally (or Docker/Podman)

## MCP Server

The booking tools are not part of this application: the AI services get them from an MCP server, through an `McpToolProvider` referenced by `toolProviderName = "mcp"`. The server is the `examples/car-booking-mcp` application (WildFly), which this example expects at `http://localhost:8090/stream` (Streamable HTTP). Start it first:

```bash
cd ../car-booking-mcp
mvn package
target/server/bin/standalone.sh -Djboss.socket.binding.port-offset=10
```

The transport, client and tool provider are declared in `microprofile-config.properties` (`dev.langchain4j.cdi.plugin.mcptransport`, `mcpclient` and `mcp`); change `mcptransport.config.url` to use another MCP server.

## Running the Demo

### Option 1: Dev Mode

```bash
mvn liberty:dev
```

### Option 2: Production Mode

```bash
mvn package
mvn liberty:start
```

To stop: `mvn liberty:stop`

## Using the Demo

### OpenAPI UI

Open your browser and navigate to:

```
http://localhost:9080/openapi/ui
```

You can interact with the REST API through the OpenAPI UI.

### REST API

```bash
# Chat service
curl -X GET 'http://localhost:9080/api/car-booking/chat?question=Hello'

# Fraud detection
curl -X GET 'http://localhost:9080/api/car-booking/fraud?name=James%20Bond'
```

## Sample Questions

Try asking:

- "Hello, how can you help me?"
- "What is your cancellation policy?"
- "What is your list of cars?"
- "My name is James Bond, please list my bookings"
- "Is my booking 123-456 cancelable?"

For fraud detection:
- James Bond
- Emilio Largo

## Configuration

All configuration is centralized in `microprofile-config.properties` (found in `resources/META-INF` folder) and can be redefined using environment variables.

---

Powered by [langchain4j-cdi](https://github.com/langchain4j/langchain4j-cdi)
