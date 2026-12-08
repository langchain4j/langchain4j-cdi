package dev.langchain4j.cdi.mcp.integrationtests.quarkus;

import dev.langchain4j.cdi.spi.RegisterAIService;
import jakarta.enterprise.context.ApplicationScoped;

/** AI service whose tools come from an MCP server, through the {@code mcp-tools} {@code McpToolProvider} bean. */
@RegisterAIService(toolProviderName = "mcp-tools", scope = ApplicationScoped.class)
public interface McpToolsAiService {

    String chat(String question);
}
