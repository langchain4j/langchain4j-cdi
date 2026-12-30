package dev.langchain4j.cdi.agenticai.tck;

import jakarta.enterprise.inject.spi.DefinitionException;
import jakarta.enterprise.inject.spi.DeploymentException;
import org.jboss.arquillian.container.spi.client.container.DeploymentExceptionTransformer;
import org.jboss.arquillian.core.spi.LoadableExtension;

/**
 * Gives back the CDI exception of a deployment that WildFly refused, as the TCK Reference Guide asks of a runner whose
 * adapter reports the failure as its own exception ("Configuring Arquillian").
 *
 * <p>WildFly reports a failed deployment with the messages of its causes only, and its Arquillian adapter passes that
 * on unchanged: the {@code @ShouldThrowException(DeploymentException.class)} tests of the TCK then find no
 * {@link DeploymentException}, though Weld refused the deployment with one. This transformer takes the place of the
 * adapter's, as the runners of the CDI TCK do: it reads the Weld exception from the message.
 *
 * <p>Only with the WildFly adapter on the class path: with an embedded container the exceptions are the real ones.
 */
public class ServerDeploymentExceptions implements DeploymentExceptionTransformer, LoadableExtension {

    private static final String WILDFLY_TRANSFORMER = "org.jboss.as.arquillian.container.ExceptionTransformer";

    @Override
    public void register(ExtensionBuilder builder) {
        Class<? extends DeploymentExceptionTransformer> wildfly;
        try {
            wildfly = Class.forName(WILDFLY_TRANSFORMER, false, getClass().getClassLoader())
                    .asSubclass(DeploymentExceptionTransformer.class);
        } catch (ClassNotFoundException e) {
            return;
        }
        builder.override(DeploymentExceptionTransformer.class, wildfly, ServerDeploymentExceptions.class);
    }

    @Override
    public Throwable transform(Throwable exception) {
        String message = messages(exception);
        if (message.contains("org.jboss.weld.exceptions.DeploymentException")
                || message.contains(DeploymentException.class.getName())) {
            return new DeploymentException(message, exception);
        }
        if (message.contains("org.jboss.weld.exceptions.DefinitionException")
                || message.contains(DefinitionException.class.getName())) {
            return new DefinitionException(message, exception);
        }
        return exception;
    }

    private static String messages(Throwable exception) {
        StringBuilder messages = new StringBuilder();
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null) {
                messages.append(cause.getMessage()).append('\n');
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return messages.toString();
    }
}
