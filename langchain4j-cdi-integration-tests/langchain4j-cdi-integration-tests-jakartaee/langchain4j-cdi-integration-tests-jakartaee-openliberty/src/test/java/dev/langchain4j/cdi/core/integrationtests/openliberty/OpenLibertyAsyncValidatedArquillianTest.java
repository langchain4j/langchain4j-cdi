package dev.langchain4j.cdi.core.integrationtests.openliberty;

import dev.langchain4j.cdi.core.integrationtests.AsyncValidatedArquillianTest;

/**
 * The server has the feature {@code concurrent-3.0}: the thread an asynchronous observer is notified on then has the
 * context of the application, which the validator of Open Liberty needs. Without the feature the workflow engine
 * validates with a validator of its own, and a phase that declares a constraint fails in the validation of Open Liberty
 * itself.
 */
public class OpenLibertyAsyncValidatedArquillianTest extends AsyncValidatedArquillianTest {}
