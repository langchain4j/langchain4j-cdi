package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;

/** Refuses the prompts that hold the word {@code secret}. */
@ApplicationScoped
public class NoSecretsInputGuardrail implements InputGuardrail {

    /** Creates a new instance. */
    public NoSecretsInputGuardrail() {}

    @Override
    public InputGuardrailResult validate(UserMessage userMessage) {
        return userMessage.singleText().contains("secret") ? fatal("No secrets") : success();
    }
}
