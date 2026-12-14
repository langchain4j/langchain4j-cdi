package dev.langchain4j.cdi.core.integrationtests;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** JAX-RS endpoint for tool guardrail integration testing. */
@Path("/tool-guardrail")
@Produces(MediaType.TEXT_PLAIN)
public class ToolGuardrailRestService {

    @Inject
    ToolGuardrailAiService aiService;

    @Inject
    ToolGuardrailAgentService agent;

    /** Creates a new instance. */
    public ToolGuardrailRestService() {}

    /**
     * Calls the AI service.
     *
     * @return the tool result that the model got
     */
    @GET
    @Path("/ai-service")
    public String aiService() {
        return aiService.chat("hello");
    }

    /**
     * Calls the agent.
     *
     * @return the tool result that the model got
     */
    @GET
    @Path("/agent")
    public String agent() {
        return agent.chat("hello");
    }
}
