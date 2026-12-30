package dev.langchain4j.cdi.agenticai.tck;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.ShouldThrowException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.AfterTestExecutionCallback;
import org.junit.jupiter.api.extension.BeforeTestExecutionCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.platform.commons.support.AnnotationSupport;
import org.junit.platform.commons.support.HierarchyTraversalMode;

/**
 * Runs the {@code @BeforeEach} and {@code @AfterEach} methods of the deployed TCK tests when the container is embedded
 * in the JVM of the tests.
 *
 * <p>The JUnit 5 extension of Arquillian skips these methods on the client side and leaves them to the test run it
 * starts inside the container. With an embedded container there is no such second run: the test method is invoked
 * directly, and the methods are never invoked. The TCK tests reset their trace recorder and their model stub in a
 * {@code @BeforeEach} method, so without it a test sees what the previous test of its class recorded.
 *
 * <p>This extension invokes them itself, once the test instance is injected. It changes nothing of the tests, and is
 * only active when the system property {@value #CONTAINER_PROPERTY} is {@value #EMBEDDED}: with a server, where
 * Arquillian runs them, it does nothing.
 */
public class EmbeddedContainerLifecycleMethods implements BeforeTestExecutionCallback, AfterTestExecutionCallback {

    static final String CONTAINER_PROPERTY = "langchain4j.cdi.agenticai.tck.container";
    static final String EMBEDDED = "embedded";

    @Override
    public void beforeTestExecution(ExtensionContext context) throws Exception {
        invoke(context, BeforeEach.class, HierarchyTraversalMode.TOP_DOWN);
    }

    @Override
    public void afterTestExecution(ExtensionContext context) throws Exception {
        invoke(context, AfterEach.class, HierarchyTraversalMode.BOTTOM_UP);
    }

    private static void invoke(
            ExtensionContext context, Class<? extends Annotation> lifecycle, HierarchyTraversalMode order)
            throws Exception {
        Class<?> testClass = context.getRequiredTestClass();
        if (!EMBEDDED.equals(System.getProperty(CONTAINER_PROPERTY)) || !hasTestableDeployment(testClass)) {
            return;
        }
        List<Method> methods = AnnotationSupport.findAnnotatedMethods(testClass, lifecycle, order);
        for (Method method : methods) {
            method.setAccessible(true);
            try {
                method.invoke(context.getRequiredTestInstance());
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof Exception cause) {
                    throw cause;
                }
                throw e;
            }
        }
    }

    /**
     * A test class whose deployment is testable: its tests run against the deployed archive. A deployment that is to
     * fail ({@code @ShouldThrowException}) runs its tests as a client, where Arquillian invokes the lifecycle methods.
     */
    private static boolean hasTestableDeployment(Class<?> testClass) {
        return AnnotationSupport.findAnnotatedMethods(testClass, Deployment.class, HierarchyTraversalMode.TOP_DOWN)
                .stream()
                .anyMatch(method -> method.getAnnotation(Deployment.class).testable()
                        && !method.isAnnotationPresent(ShouldThrowException.class));
    }
}
