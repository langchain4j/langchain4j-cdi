package dev.langchain4j.cdi.mcp.modulepathconsumer;

import dev.langchain4j.cdi.agent.spi.SubAgentExecutorProvider;
import jakarta.enterprise.inject.spi.Extension;
import java.util.List;
import java.util.ServiceLoader;
import java.util.stream.Collectors;

/**
 * Step (5) of the gate for the Jakarta Agentic AI modules: the portable extension, without which no agent runs, and the
 * provider that runs a Jakarta agent as a sub-agent of a LangChain4j topology must be bound on the module path.
 *
 * <p>Like {@link McpServerSpiBinding}, it reads the provider types without instantiating them and exits non-zero when
 * one is missing.
 */
public final class AgenticAiServiceBinding {

    private AgenticAiServiceBinding() {}

    public static void main(String[] args) {
        boolean extension = isBound(
                ServiceLoader.load(Extension.class),
                "dev.langchain4j.cdi.agenticai.portableextension.AgenticAiPortableExtension",
                "dev.langchain4j.cdi.agenticai.portable");
        boolean subAgents = isBound(
                ServiceLoader.load(SubAgentExecutorProvider.class),
                "dev.langchain4j.cdi.agenticai.workflow.JakartaAgentSubAgentProvider",
                "dev.langchain4j.cdi.agenticai");
        if (!extension || !subAgents) {
            System.exit(1);
        }
    }

    private static boolean isBound(ServiceLoader<?> loader, String expected, String module) {
        List<String> providers =
                loader.stream().map(provider -> provider.type().getName()).collect(Collectors.toList());
        if (!providers.contains(expected)) {
            System.err.println("No " + expected + " bound on the module path; providers found: " + providers
                    + ". Check the 'provides' clause of " + module + ".");
            return false;
        }
        System.out.println("Bound on the module path: " + expected);
        return true;
    }
}
