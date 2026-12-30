package dev.langchain4j.cdi.agenticai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;
import jakarta.json.bind.JsonbException;
import jakarta.json.bind.annotation.JsonbTypeSerializer;
import jakarta.json.bind.serializer.JsonbSerializer;
import jakarta.json.bind.serializer.SerializationContext;
import jakarta.json.stream.JsonGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

class PromptRendererTest {

    private static final Jsonb JSONB = JsonbBuilder.create();

    public record Person(String name, int age) {}

    public enum Level {
        HIGH;

        @Override
        public String toString() {
            return "High level";
        }
    }

    @JsonbTypeSerializer(Unserialisable.Serializer.class)
    public static class Unserialisable {
        public static class Serializer implements JsonbSerializer<Unserialisable> {
            @Override
            public void serialize(Unserialisable obj, JsonGenerator generator, SerializationContext ctx) {
                throw new JsonbException("intentional serialization failure");
            }
        }
    }

    @AfterAll
    static void close() throws Exception {
        JSONB.close();
    }

    private static String render(String prompt, Object... parameters) {
        return PromptRenderer.render(prompt, parameters, JSONB);
    }

    @Test
    void aPromptWithoutParameterIsSentAsIs() {
        assertThat(render("Hello {name}")).isEqualTo("Hello {name}");
        assertThat(PromptRenderer.render("Hello", null, JSONB)).isEqualTo("Hello");
    }

    @Test
    void placeholdersAreReplacedInOrder() {
        assertThat(render("Hello {} and {}", "Alice", "Bob")).isEqualTo("Hello Alice and Bob");
        assertThat(render("{}{}", "a", "b")).isEqualTo("ab");
    }

    @Test
    void aStringIsNotEscaped() {
        assertThat(render("Say: {}", "He said \"hi\"\nthen left")).isEqualTo("Say: He said \"hi\"\nthen left");
    }

    @Test
    void aParameterIsNotScannedForPlaceholders() {
        assertThat(render("{} then {}", "{}", "last")).isEqualTo("{} then last");
    }

    @Test
    void onlyTheExactTokenIsAPlaceholder() {
        assertThat(render("{name} and { } stay, {} is substituted", "x"))
                .isEqualTo("{name} and { } stay, x is substituted");
    }

    @Test
    void valuesThatAreJsonStringsAreWrittenAsPlainText() {
        assertThat(render("Level: {}", Level.HIGH)).isEqualTo("Level: HIGH");
        assertThat(render("On {}", LocalDate.of(2026, 7, 30))).isEqualTo("On 2026-07-30");
        assertThat(render("Initial {}", 'x')).isEqualTo("Initial x");
    }

    @Test
    void numbersBooleansAndNullAreWrittenAsJson() {
        assertThat(render("{} {} {} {}", 25, new BigDecimal("1.50"), true, null))
                .isEqualTo("25 1.50 true null");
    }

    @Test
    void objectsAndCollectionsAreWrittenAsJson() {
        String person = render("{}", new Person("Alice", 30));
        assertThat(JSONB.fromJson(person, Person.class)).isEqualTo(new Person("Alice", 30));

        assertThat(render("{}", List.of("a", "b"))).isEqualTo("[\"a\",\"b\"]");
        assertThat(render("{}", Map.of("k", 1))).isEqualTo("{\"k\":1}");
    }

    @Test
    void withoutPlaceholderTheParameterFollowsThePromptOnANewLine() {
        String rendered = render("Analyze this", new Person("Alice", 30));

        assertThat(rendered).startsWith("Analyze this\n");
        assertThat(JSONB.fromJson(rendered.substring("Analyze this\n".length()), Person.class))
                .isEqualTo(new Person("Alice", 30));
        assertThat(render("Summarize", "Some text")).isEqualTo("Summarize\nSome text");
    }

    @Test
    void theNumberOfParametersMustFitThePrompt() {
        assertThatThrownBy(() -> render("one {} here", "a", "b"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1 {} placeholder(s) and 2 parameter(s)");
        assertThatThrownBy(() -> render("two {} and {}", "only")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> render("one {} here")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> render("Analyze this", "a", "b"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at most one parameter");
    }

    @Test
    void aNullPromptIsRefused() {
        assertThatThrownBy(() -> render(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> render(null, "x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aParameterThatCannotBeSerialisedIsRefused() {
        assertThatThrownBy(() -> render("process {}", new Unserialisable()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Parameter 1")
                .hasMessageContaining("Unserialisable")
                .hasCauseInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> render("process", new Unserialisable())).isInstanceOf(IllegalArgumentException.class);
    }
}
