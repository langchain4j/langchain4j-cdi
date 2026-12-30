package dev.langchain4j.cdi.example.offer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stands for Ollama in the tests: answers the chat requests of the application with fixed texts, and keeps what it was
 * sent. The application is the one the build packaged, with its own configuration; only the address of Ollama differs.
 */
final class OllamaStub implements AutoCloseable {

    /** The port the server of the tests is told to find Ollama at, see {@code arquillian.xml}. */
    static final int PORT = Integer.getInteger("ollama.stub.port", 18434);

    private final HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile List<String> answers = List.of("");
    private volatile boolean down;

    OllamaStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
        server.createContext("/api/chat", this::chat);
        server.start();
    }

    /** Forgets the requests, and answers the next ones with these texts, in this order; the last one is repeated. */
    void answerWith(String... texts) {
        requests.clear();
        answers = List.of(texts);
        down = false;
    }

    /** Forgets the requests, and fails the next ones. */
    void fail() {
        requests.clear();
        down = true;
    }

    /** @return the chat requests received since the stub was last told what to do, as the JSON they were sent as */
    List<String> requests() {
        return List.copyOf(requests);
    }

    private void chat(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (down) {
                exchange.sendResponseHeaders(500, -1);
                return;
            }
            String answer = answers.get(Math.min(requests.size(), answers.size()) - 1);
            // The answer of Ollama to a chat request that does not stream
            byte[] body =
                    ("{\"model\":\"stub\",\"created_at\":\"2026-01-01T00:00:00Z\",\"message\":{\"role\":\"assistant\","
                                    + "\"content\":\"" + escaped(answer) + "\"},\"done\":true,\"done_reason\":\"stop\","
                                    + "\"prompt_eval_count\":1,\"eval_count\":1}")
                            .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    /** @return the text as the content of a JSON string */
    private static String escaped(String text) {
        StringBuilder json = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                json.append('\\').append(c);
            } else if (c < ' ') {
                json.append(String.format("\\u%04x", (int) c));
            } else {
                json.append(c);
            }
        }
        return json.toString();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
