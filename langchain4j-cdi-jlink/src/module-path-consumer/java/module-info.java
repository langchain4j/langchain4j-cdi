/**
 * Stand-in for a downstream application compiled on a strict module path against the MCP server and the
 * Jakarta Agentic AI modules.
 *
 * <p>This module is never packaged nor deployed: it exists only so that the {@code jlink-vidocq} profile can prove, at
 * build time, that every type {@code langchain4j-cdi-mcp/README.md} and {@code docs/content/jakarta-agentic-ai.md}
 * document as user-facing is actually <em>readable</em> by a consumer module. Reflection-only access (their modules are
 * {@code open}) is not enough here — {@code javac} needs real {@code exports}. It also proves,
 * by running {@code McpServerSpiBinding} and {@code AgenticAiServiceBinding}, that the service providers of these
 * modules are bound on the module path, which only a {@code provides} clause does.
 */
module dev.langchain4j.cdi.mcp.modulepathconsumer {
    requires dev.langchain4j.cdi.mcp.server;
    requires dev.langchain4j.cdi.agenticai;
    requires jakarta.cdi;
    requires jakarta.inject;

    uses org.mcpjava.server.spi.McpServerSPI;
    uses jakarta.enterprise.inject.spi.Extension;
    uses dev.langchain4j.cdi.agent.spi.SubAgentExecutorProvider;
}
