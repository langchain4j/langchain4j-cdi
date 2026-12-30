package dev.langchain4j.cdi.example.offer;

import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

/** Serves the REST resources of the offer desk at the root of the application. */
@ApplicationPath("/")
public class OfferApplication extends Application {}
