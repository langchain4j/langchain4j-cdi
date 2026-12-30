package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * The {@code LargeLanguageModel} of the application, in the build profile {@code own-model} only: it takes the place of
 * the one LangChain4j CDI provides. Nothing injects it, the phases of the agents take it as a parameter.
 */
@ApplicationScoped
@IfBuildProfile("own-model")
public class OwnLargeLanguageModel implements LargeLanguageModel {

    /** Creates a new instance. */
    public OwnLargeLanguageModel() {}

    @Override
    public String query(String prompt) {
        return "own";
    }

    @Override
    public <T> T query(String prompt, Class<T> resultType) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String query(String prompt, Object... parameters) {
        return "own";
    }

    @Override
    public <T> T query(String prompt, Class<T> resultType, Object... parameters) {
        throw new UnsupportedOperationException();
    }

    @Override
    public <T> T unwrap(Class<T> implClass) {
        return implClass.cast(this);
    }
}
