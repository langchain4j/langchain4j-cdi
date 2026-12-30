package dev.langchain4j.cdi.agenticai.tck;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import org.jboss.arquillian.container.spi.client.deployment.DeploymentDescription;
import org.jboss.arquillian.container.spi.event.container.BeforeDeploy;
import org.jboss.arquillian.container.test.spi.client.deployment.ApplicationArchiveProcessor;
import org.jboss.arquillian.core.api.annotation.Observes;
import org.jboss.arquillian.core.spi.LoadableExtension;
import org.jboss.arquillian.test.spi.TestClass;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.spec.WebArchive;

/**
 * Adds the implementation to the archives of the TCK when they are deployed to a server: the Jakarta Agentic AI API,
 * langchain4j-cdi and LangChain4j, the jars of the directory named by the system property {@value #LIBRARIES_PROPERTY},
 * which the build fills with the dependencies of scope {@code compile} of this module.
 *
 * <p>Arquillian gives an {@link ApplicationArchiveProcessor} the testable deployments only. A deployment that is to
 * fail ({@code @ShouldThrowException}) needs the implementation as well, or nothing makes it fail: it is completed just
 * before it is deployed ({@link FailingDeployments}).
 *
 * <p>Without the property, as with an embedded container whose class path already has all of this, the archives are
 * left as the TCK makes them.
 */
public class ImplementationLibraries implements ApplicationArchiveProcessor, LoadableExtension {

    static final String LIBRARIES_PROPERTY = "langchain4j.cdi.agenticai.tck.libraries";

    @Override
    public void register(ExtensionBuilder builder) {
        builder.service(ApplicationArchiveProcessor.class, ImplementationLibraries.class);
        builder.observer(FailingDeployments.class);
    }

    @Override
    public void process(Archive<?> archive, TestClass testClass) {
        addImplementation(archive);
    }

    /** Completes the deployments that Arquillian does not give to the archive processors. */
    public static class FailingDeployments {

        public void completeArchive(@Observes BeforeDeploy event) {
            DeploymentDescription deployment = event.getDeployment();
            if (deployment.isArchiveDeployment() && deployment.getExpectedException() != null) {
                addImplementation(deployment.getArchive());
            }
        }
    }

    static void addImplementation(Archive<?> archive) {
        String directory = System.getProperty(LIBRARIES_PROPERTY);
        if (directory == null || directory.isBlank() || !(archive instanceof WebArchive webArchive)) {
            return;
        }
        File[] libraries = new File(directory).listFiles((dir, name) -> name.endsWith(".jar"));
        if (libraries == null || libraries.length == 0) {
            throw new IllegalStateException("No implementation library in " + directory
                    + ": the build is to copy them there before the tests run");
        }
        Arrays.sort(libraries, Comparator.comparing(File::getName));
        if (webArchive.contains("WEB-INF/lib/" + libraries[0].getName())) {
            return;
        }
        webArchive.addAsLibraries(libraries);
    }
}
