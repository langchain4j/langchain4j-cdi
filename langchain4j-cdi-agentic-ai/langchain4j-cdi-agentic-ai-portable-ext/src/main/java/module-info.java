/**
 * Portable CDI extension that makes the classes annotated with {@code jakarta.ai.agent.Agent} run as Jakarta Agentic AI
 * agents on traditional Jakarta EE servers (WildFly, GlassFish, Liberty).
 */
open module dev.langchain4j.cdi.agenticai.portable {
    requires jakarta.cdi;
    requires dev.langchain4j.cdi.agenticai;
    requires java.logging;

    provides jakarta.enterprise.inject.spi.Extension with
            dev.langchain4j.cdi.agenticai.portableextension.AgenticAiPortableExtension;
}
