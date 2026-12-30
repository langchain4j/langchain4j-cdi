package dev.langchain4j.cdi.agenticai.llm;

import dev.langchain4j.cdi.core.config.spi.LLMConfig;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** The langchain4j-cdi configuration of the tests: what the tests put in {@link #VALUES}. */
public class TestLlmConfig extends LLMConfig {

    static final Map<String, String> VALUES = new ConcurrentHashMap<>();

    @Override
    public void init() {}

    @Override
    public Set<String> getPropertyKeys() {
        return VALUES.keySet();
    }

    @Override
    public String getValue(String key) {
        return VALUES.get(key);
    }
}
