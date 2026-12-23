package com.kronos.benchmark.core.resolver;

import com.kronos.benchmark.core.exception.TemplateException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Fills placeholders such as {@code {{user.data.vehicleId}}}.
 *
 * <p>A text that is exactly one placeholder is replaced by the value with its JSON type. A placeholder inside longer
 * text becomes text. There are no expressions: a placeholder is only the path of a variable.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TemplateResolver {

    // No brace may touch the placeholder from outside, otherwise {{{name}}} would pass as a placeholder in braces.
    private static final Pattern PLACEHOLDER = Pattern.compile(
            "(?<!\\{)\\{\\{\\s*([A-Za-z][A-Za-z0-9_-]*(?:\\.[A-Za-z0-9][A-Za-z0-9_-]*)*)\\s*}}(?!})");

    /** Fills every placeholder in a JSON template. The template itself is not changed. */
    public static JsonNode resolve(JsonNode template, JsonNode variables) {
        if (template.isString()) {
            String text = template.asString();
            Matcher matcher = PLACEHOLDER.matcher(text);
            if (matcher.matches()) {
                return lookUp(matcher.group(1), variables);
            }
            return JsonNodeFactory.instance.stringNode(resolveText(text, variables));
        }
        if (template instanceof ObjectNode object) {
            ObjectNode result = JsonNodeFactory.instance.objectNode();
            for (Map.Entry<String, JsonNode> property : object.properties()) {
                result.set(property.getKey(), resolve(property.getValue(), variables));
            }
            return result;
        }
        if (template instanceof ArrayNode array) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            for (JsonNode item : array) {
                result.add(resolve(item, variables));
            }
            return result;
        }
        return template;
    }

    /** Fills placeholders in a text. */
    public static String resolveText(String template, JsonNode variables) {
        return replace(template, variables, UnaryOperator.identity());
    }

    /** Fills placeholders in a URL part. Only inserted values are encoded, so they cannot add path or query parts. */
    public static String resolveUrlPart(String template, JsonNode variables) {
        return replace(template, variables, TemplateResolver::encode);
    }

    /** Percent-encodes a text for use in a path segment or query value. */
    public static String encode(String value) {
        String encoded = URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
        // A segment of dots would be removed by URL normalization and change the path.
        return encoded.equals(".") || encoded.equals("..") ? encoded.replace(".", "%2E") : encoded;
    }

    /** Names of all variables used in a JSON template. */
    public static Set<String> variablesIn(JsonNode template) {
        Set<String> names = new LinkedHashSet<>();
        collect(template, names);
        return names;
    }

    /** Names of all variables used in a text. Throws when the text has braces that are not a valid placeholder. */
    public static Set<String> variablesIn(String template) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        String rest = matcher.replaceAll("");
        if (rest.contains("{{") || rest.contains("}}")) {
            throw new TemplateException("\"" + template + "\" is not a valid placeholder. Use {{name}} or {{name.part}}");
        }
        return names;
    }

    private static void collect(JsonNode template, Set<String> names) {
        if (template.isString()) {
            names.addAll(variablesIn(template.asString()));
        } else {
            for (JsonNode child : template) {
                collect(child, names);
            }
        }
    }

    private static String replace(String template, JsonNode variables, UnaryOperator<String> encoder) {
        if (template.indexOf("{{") < 0) {
            return template;
        }
        return PLACEHOLDER.matcher(template).replaceAll(match -> {
            JsonNode value = lookUp(match.group(1), variables);
            if (value.isContainer() || value.isNull()) {
                throw new TemplateException("{{" + match.group(1) + "}} is not a single value, so it cannot be part of a text");
            }
            String text = value.isBigDecimal() ? value.decimalValue().toPlainString() : value.asString();
            return Matcher.quoteReplacement(encoder.apply(text));
        });
    }

    private static JsonNode lookUp(String name, JsonNode variables) {
        JsonNode value = variables;
        int start = 0;
        while (start <= name.length()) {
            int dot = name.indexOf('.', start);
            int end = dot < 0 ? name.length() : dot;
            value = value.path(name.substring(start, end));
            start = end + 1;
        }
        if (value.isMissingNode()) {
            throw new TemplateException("Variable {{" + name + "}} has no value");
        }
        return value;
    }
}
