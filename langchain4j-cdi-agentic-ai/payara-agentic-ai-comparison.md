# Payara Agentic AI vs langchain4j-cdi

As of 2026-12-18.

## Summary

Payara's Jakarta Agentic AI module ([appserver/agentic-ai](https://github.com/payara/Payara/tree/main/appserver/agentic-ai),
commit `88f4738`, 16 Dec 2026) is about half the size of ours and covers only the M1 basics. It differs from the M1 TCK
and upstream `main` on three behaviours: it stops early after a handled exception, it stops on a `void` decision, and
nested workflows break its context.

The comparison is against our `langchain4j-cdi-agentic-ai` module tree on the `agentic_ai` branch, using the reading of
the spec and TCK in our plan (`agentic-ai.md`).

## Size and scope

| Aspect | Payara `appserver/agentic-ai` | langchain4j-cdi `langchain4j-cdi-agentic-ai` |
| --- | --- | --- |
| Code | 1 module, 18 classes, ~2.5k lines with licence headers | core, portable ext, build-compatible ext, TCK runner; ~5.7k main and ~7.8k test lines |
| Tests | none in that tree | M1 TCK on Weld and WildFly; agent suite on Quarkus, Helidon, WildFly, Open Liberty, Payara |
| Packaging | OSGi bundle inside the server; only the extension package is exported | jars in the application (`WEB-INF/lib`) |
| CDI hosts | Payara's Weld only (portable extension) | Weld, ArC, Helidon (portable and build-compatible) |
| Model | own HTTP clients for Ollama, Anthropic, Vertex (token from `gcloud`), set with `payara.agentic.llm.*`; default is a no-op model returning an empty string | any LangChain4j `ChatModel` bean; `@LlmSettings` adds tools, RAG, guardrails, listeners |
| Programmatic API | none ("reserved for future") | `AgentRunner`, `WorkflowState` |
| Bridges | none | `@SubAgent`, Jakarta agents as sub-agents of LangChain4j topologies |

## Behavioural differences

The first three go against the M1 TCK notes or upstream `main`; the rest are gaps or risks.

1. **Handled exception.** When a `@HandleException` method returns normally, Payara skips the remaining
   `@Decision`/`@Action` steps and runs `@Outcome`. We go on with the next step, as point 7 of the M1 TCK notes and
   upstream `main` require.
2. **`void @Decision`.** Payara stops the workflow on a `null` decision result, so a `void` decision always stops it.
   We stop only on `null` from a non-void decision.
3. **Nested workflows.** Payara's `@WorkflowScoped` context is one `ThreadLocal<Map>`. A phase that fires an event
   starting another agent on the same thread:
    - replaces the outer map on `activate()`, then removes it on the inner `deactivate()`;
    - loses the outer agent's beans, whose `@PreDestroy` never runs;
    - makes the outer agent's next phase fail with `ContextNotActiveException`.

   Our context stack handles this, and upstream `main` tests it.
4. **Trigger observer.** Payara builds it with only `beanClass` and `observedType`, the raw `Class`:
    - `@ObservesAsync` is ignored, so `fireAsync` never starts the agent;
    - event qualifiers are ignored, so qualified and unqualified events both start it;
    - `IF_EXISTS`, `@Priority` and `during` are ignored;
    - a parameterized event type loses its type argument.

   We carry all of these (`TriggerObserver`, `TriggerMethod`).
5. **Phase invocation.** Payara calls `method.invoke` on the client proxy from `getReference`, after `setAccessible`.
   Interceptors apply to non-private methods. A private phase method probably runs on the proxy object, whose fields
   are empty. We invoke on the contextual instance.
6. **Parameter resolution.** Payara looks beans up by raw class only:
    - no qualifiers, no `Instance<>`, no generic types;
    - a missing bean silently gives `null`;
    - creational contexts of `@Dependent` beans are never released;
    - it uses the extension's `BeanManager`, which on Payara 6 did not see `WEB-INF/classes` (the reason for our
      `ApplicationBeans`). Being built into the server may avoid this.
7. **LLM conversation.** Payara's `LargeLanguageModel` is a `@Dependent` bean; each instance keeps its own `ArrayList`
   of turns.
    - Phases taking it as a parameter share the instance the engine resolves for each run.
    - A field injected into an `@ApplicationScoped` agent keeps one conversation across all workflows and threads: it
      grows without limit and is not thread-safe.
    - Payara skips its own model only for an application managed bean, so a model from a producer method is ambiguous
      with it.
8. **Structured output.** `query(prompt, Class)` passes the raw reply to JSON-B, with no schema in the prompt and no
   stripping of code fences. Parameters: strings as plain text, everything else as JSON, so an enum becomes `"RED"`
   with quotes. Upstream `main` wants enums and numbers as plain text, as our `PromptRenderer` does.
9. **Validation and deployment errors.**
    - Payara throws `DefinitionException` at the first problem; we collect all errors of an agent.
    - Payara takes the handler's exception parameter at any position; we require it first.
    - Payara adds `@WorkflowScoped` unless the agent is `@WorkflowScoped` or `@ApplicationScoped`, so a
      `@RequestScoped` agent ends with two scopes.
    - Payara accepts session-bean agents and gives agents no bean name.
    - Payara uses `Validation.buildDefaultValidatorFactory()`, not the container's `Validator` bean.
10. **Failure surface.** Payara relies on Weld wrapping what the observer throws, and wraps checked exceptions in a
    `RuntimeException`, so the phase's exception sits one cause deeper. We build the `ObserverException` with the
    phase's exception as its direct cause.

## Where they match

- `@Observes` is removed from the trigger and a synthetic observer is registered per agent.
- Declaration order is read from the class file. Payara's `ClassMethodOrder` keys by method name only, so overloads
  collapse and inherited phases fall to the end; our `MethodDeclarationOrder` keeps them in place.
- Steps are ordered by `@Priority`, then `order`, then declaration order, and an agent orders all its steps or none.
- The handler with the most specific exception type wins.
- The most recently produced value of a type wins, and a `Result`'s `details()` is published.

## Worth borrowing

Very little. The one idea is a configurable system prompt sent with Anthropic `cache_control`, which we could offer
through `@LlmSettings` or a `SystemMessageProvider`.

## Caveats

- Payara's TCK results and any tests outside `appserver/agentic-ai` were not checked.
- Point 5 comes from reading the code, not from running it.
