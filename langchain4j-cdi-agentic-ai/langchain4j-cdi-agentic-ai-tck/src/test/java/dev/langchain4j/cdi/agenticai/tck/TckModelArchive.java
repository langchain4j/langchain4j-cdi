package dev.langchain4j.cdi.agenticai.tck;

import org.jboss.arquillian.container.test.spi.client.deployment.ApplicationArchiveProcessor;
import org.jboss.arquillian.core.spi.LoadableExtension;
import org.jboss.arquillian.test.spi.TestClass;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.spec.WebArchive;

/**
 * Adds the model the TCK asks for, {@link TckChatModel}, to every testable archive: it is the default {@code ChatModel}
 * bean the {@code LargeLanguageModel} of the implementation sends its prompts to. Setting up the model is the part of a
 * TCK run the guide leaves to the implementation.
 */
public class TckModelArchive implements ApplicationArchiveProcessor, LoadableExtension {

    @Override
    public void register(ExtensionBuilder builder) {
        builder.service(ApplicationArchiveProcessor.class, TckModelArchive.class);
    }

    @Override
    public void process(Archive<?> archive, TestClass testClass) {
        if (archive instanceof WebArchive webArchive) {
            webArchive.addClass(TckChatModel.class);
        }
    }
}
