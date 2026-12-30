package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentJournal;
import dev.langchain4j.cdi.integrationtests.agentsuite.SuiteChatModel;
import jakarta.ai.agent.Agent;
import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.EmptyAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.jboss.shrinkwrap.resolver.api.maven.Maven;

/**
 * The archive of an application that uses Jakarta Agentic AI on a Jakarta EE server, without its own classes. The
 * server has nothing of the specification: the API, the core module and the portable extension are libraries of the
 * archive.
 */
final class AgentSuiteArchive {

    private static final String AGENTIC_AI = "../../../langchain4j-cdi-agentic-ai/langchain4j-cdi-agentic-ai-";

    private AgentSuiteArchive() {}

    /**
     * Creates the archive.
     *
     * @param name the name of the archive
     * @return an archive with the libraries, the configuration, the chat model it names and the journal of the agents
     */
    static WebArchive create(String name) throws IOException, URISyntaxException {
        File[] built = {
            builtJar("../../../langchain4j-cdi-portable-ext/target", "langchain4j-cdi-portable-ext-"),
            builtJar("../../../langchain4j-cdi-core/target", "langchain4j-cdi-core-"),
            builtJar(AGENTIC_AI + "core/target", "langchain4j-cdi-agentic-ai-core-"),
            builtJar(AGENTIC_AI + "portable-ext/target", "langchain4j-cdi-agentic-ai-portable-ext-"),
            // The API of the specification
            new File(Agent.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI())
        };
        File[] resolved = Maven.resolver()
                .loadPomFromFile("pom.xml")
                .importRuntimeDependencies()
                .resolve("dev.langchain4j.cdi:langchain4j-cdi-portable-ext", "dev.langchain4j:langchain4j-agentic")
                .withTransitivity()
                .asFile();
        // The modules of this project come from their build, not from the local repository
        File[] libraries = Stream.concat(
                        Stream.of(built),
                        Stream.of(resolved).filter(file -> !file.getName().startsWith("langchain4j-cdi-")))
                .toArray(File[]::new);

        return ShrinkWrap.create(WebArchive.class, name)
                .addClasses(
                        AgentJournal.class,
                        // The configuration names it
                        SuiteChatModel.class,
                        SuiteChatModel.SuiteChatModelBuilder.class,
                        JaxRsApplication.class,
                        DummyLLConfig.class)
                .addAsLibraries(libraries)
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml")
                .addAsResource("agent-suite-llm-config.properties", "llm-config.properties")
                .addAsResource("META-INF/services/jakarta.enterprise.inject.spi.Extension")
                .addAsResource("META-INF/services/dev.langchain4j.cdi.core.config.spi.LLMConfig");
    }

    private static File builtJar(String folder, String prefix) throws IOException {
        List<Path> jars;
        try (Stream<Path> files = Files.list(Path.of(folder))) {
            jars = files.filter(file -> {
                        String name = file.getFileName().toString();
                        return name.startsWith(prefix)
                                && name.endsWith(".jar")
                                && !name.endsWith("-sources.jar")
                                && !name.endsWith("-javadoc.jar")
                                && !name.endsWith("-tests.jar");
                    })
                    .sorted()
                    .toList();
        }
        if (jars.size() != 1) {
            throw new IllegalStateException("Expected one " + prefix + "*.jar in " + folder + " but found " + jars
                    + ": build that module first (mvn package), or clean it");
        }
        return jars.get(0).toFile();
    }
}
