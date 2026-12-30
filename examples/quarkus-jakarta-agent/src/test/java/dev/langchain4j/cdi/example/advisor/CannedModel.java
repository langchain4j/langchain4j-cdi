package dev.langchain4j.cdi.example.advisor;

import jakarta.ai.agent.LargeLanguageModel;
import jakarta.enterprise.context.ApplicationScoped;

/**
 * The model of the tests: a {@code LargeLanguageModel} bean of the application takes the place of the one LangChain4j
 * CDI provides, so the tests need no Ollama.
 */
@ApplicationScoped
public class CannedModel implements LargeLanguageModel {

    @Override
    public String query(String prompt) {
        return "A family car. You asked: " + prompt;
    }

    @Override
    public <T> T query(String prompt, Class<T> resultType) {
        throw new UnsupportedOperationException();
    }

    @Override
    public String query(String prompt, Object... parameters) {
        return "A family car, for " + parameters[0];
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
