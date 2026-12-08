package dev.langchain4j.cdi.mcp.integrationtests.quarkus;

import static dev.langchain4j.cdi.mcp.integrationtests.McpTestConstants.GET_WEATHER;
import static dev.langchain4j.cdi.mcp.integrationtests.McpTestConstants.GREET;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

/**
 * Verifies that {@code @RegisterAIService(toolProviderName = ...)} gives an AI service the tools of an MCP server: the
 * {@code McpToolProvider}, its {@code McpClient} and transport are created from configuration (see
 * {@code application.properties}) and point at this application's own {@code /mcp} endpoint.
 */
@QuarkusTest
class McpToolProviderIntegrationTest {

    @Inject
    McpToolsAiService aiService;

    @Inject
    ToolCallingChatModel chatModel;

    @Test
    void aiServiceShouldCallToolOfMcpServer() {
        String answer = aiService.chat("What is the weather in Paris?");

        assertThat(chatModel.offeredToolNames()).contains(GET_WEATHER, GREET);
        assertThat(answer).isEqualTo("Sunny, 22C in Paris");
    }
}
