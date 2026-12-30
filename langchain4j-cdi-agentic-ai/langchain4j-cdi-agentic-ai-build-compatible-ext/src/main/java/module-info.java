/**
 * Build-compatible CDI extension that makes the classes annotated with {@code jakarta.ai.agent.Agent} run as Jakarta
 * Agentic AI agents on ahead-of-time frameworks (Quarkus, Helidon).
 */
open module dev.langchain4j.cdi.agenticai.buildcompatible {
    requires jakarta.cdi;
    requires jakarta.annotation;
    requires dev.langchain4j.cdi.agenticai;
    requires java.logging;

    provides jakarta.enterprise.inject.build.compatible.spi.BuildCompatibleExtension with
            dev.langchain4j.cdi.agenticai.buildcompatible.AgenticAiBuildCompatibleExtension;
}
