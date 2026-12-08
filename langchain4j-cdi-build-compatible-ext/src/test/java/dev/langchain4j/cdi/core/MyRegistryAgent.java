package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.spi.RegisterRegistryAgent;

@RegisterRegistryAgent(name = "counterFromRegistry", registryName = "registeredCounter")
public interface MyRegistryAgent {}
