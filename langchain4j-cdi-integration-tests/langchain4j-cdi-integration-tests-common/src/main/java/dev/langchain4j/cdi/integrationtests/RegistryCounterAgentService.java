package dev.langchain4j.cdi.integrationtests;

import dev.langchain4j.cdi.spi.RegisterRegistryAgent;

/** The {@code registeredCounter} agent of the {@link TestAgentsRegistry}, exposed as a CDI bean. */
@RegisterRegistryAgent(name = "counterFromRegistry", registryName = "registeredCounter")
public interface RegistryCounterAgentService {}
