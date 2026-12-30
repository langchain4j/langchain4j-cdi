package dev.langchain4j.cdi.agenticai.llm;

import jakarta.json.bind.Jsonb;

/**
 * Builds the text sent to the model from a prompt and its parameters, as {@code LargeLanguageModel.query} specifies it.
 *
 * <ul>
 *   <li>Each <code>{}</code> of the prompt is replaced with a parameter, in order. Only that exact token is a
 *       placeholder: <code>{name}</code> and <code>{ }</code> are plain text. There must be as many parameters as
 *       placeholders.
 *   <li>A prompt without placeholder takes at most one parameter, which is added on a new line after the prompt.
 *   <li>A parameter is written the way JSON Binding serialises it, except that a value serialised as a JSON string (a
 *       string, an enum, a date, ...) is written as that string, without quotes or escapes.
 * </ul>
 */
final class PromptRenderer {

    private static final String PLACEHOLDER = "{}";

    private PromptRenderer() {}

    /**
     * @param prompt the prompt, with or without placeholders
     * @param parameters the parameters; {@code null} is the same as none
     * @param jsonb serialises the parameters
     * @return the text to send to the model
     * @throws IllegalArgumentException when the prompt is {@code null}, when the number of parameters does not fit the
     *     prompt, or when a parameter cannot be serialised
     */
    static String render(String prompt, Object[] parameters, Jsonb jsonb) {
        if (prompt == null) {
            throw new IllegalArgumentException("The prompt is null");
        }
        Object[] values = parameters == null ? new Object[0] : parameters;
        int placeholders = countPlaceholders(prompt);
        if (placeholders == 0) {
            if (values.length == 0) {
                return prompt;
            }
            if (values.length > 1) {
                throw new IllegalArgumentException("The prompt has no {} placeholder and " + values.length
                        + " parameters: without placeholder it takes at most one parameter");
            }
            return prompt + "\n" + text(values[0], 0, jsonb);
        }
        if (placeholders != values.length) {
            throw new IllegalArgumentException(
                    "The prompt has " + placeholders + " {} placeholder(s) and " + values.length + " parameter(s)");
        }
        StringBuilder rendered = new StringBuilder(prompt.length() + 16 * values.length);
        int from = 0;
        for (int i = 0; i < values.length; i++) {
            int placeholder = prompt.indexOf(PLACEHOLDER, from);
            rendered.append(prompt, from, placeholder).append(text(values[i], i, jsonb));
            from = placeholder + PLACEHOLDER.length();
        }
        return rendered.append(prompt, from, prompt.length()).toString();
    }

    private static int countPlaceholders(String prompt) {
        int count = 0;
        for (int at = prompt.indexOf(PLACEHOLDER); at >= 0; at = prompt.indexOf(PLACEHOLDER, at + 2)) {
            count++;
        }
        return count;
    }

    private static String text(Object value, int index, Jsonb jsonb) {
        if (value == null) {
            return "null";
        }
        if (value instanceof CharSequence || value instanceof Character) {
            return value.toString();
        }
        try {
            String json = jsonb.toJson(value);
            // A JSON string is read back, to drop its quotes and escapes
            return json.startsWith("\"") ? jsonb.fromJson(json, String.class) : json;
        } catch (RuntimeException | StackOverflowError e) {
            // StackOverflowError: a map or a collection that contains itself
            throw new IllegalArgumentException(
                    "Parameter " + (index + 1) + " of the prompt, of type "
                            + value.getClass().getName() + ", cannot be serialised with JSON Binding",
                    e);
        }
    }
}
