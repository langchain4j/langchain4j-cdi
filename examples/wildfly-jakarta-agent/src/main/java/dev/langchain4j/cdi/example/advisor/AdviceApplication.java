package dev.langchain4j.cdi.example.advisor;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

/** Serves the REST resources of the rental desk at the root of the application. */
@ApplicationPath("/")
public class AdviceApplication extends Application {}
