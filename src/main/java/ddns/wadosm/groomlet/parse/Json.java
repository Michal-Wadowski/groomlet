package ddns.wadosm.groomlet.parse;

import tools.jackson.core.json.JsonReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

/**
 * Lenient JSON reading for data embedded in portal pages, and null-safe access to it.
 */
public final class Json {

    // Some portals put raw newlines inside JSON-LD strings
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
            .build();

    private Json() {
    }

    public static JsonNode parse(String json) {
        return MAPPER.readTree(json);
    }

    public static Optional<String> text(JsonNode node, String... path) {
        return node(node, path).filter(value -> !value.isNull() && value.isValueNode())
                .map(JsonNode::asString)
                .map(String::strip)
                .filter(value -> !value.isEmpty());
    }

    public static Optional<Double> number(JsonNode node, String... path) {
        return node(node, path).filter(value -> !value.isNull()).flatMap(value -> value.isNumber()
                ? Optional.of(value.asDouble())
                : Texts.number(value.asString()));
    }

    public static Optional<JsonNode> node(JsonNode node, String... path) {
        JsonNode current = node;
        for (String key : path) {
            if (current == null || current.isNull() || current.isMissingNode()) {
                return Optional.empty();
            }
            current = current.get(key);
        }
        return current == null || current.isMissingNode() || current.isNull() ? Optional.empty() : Optional.of(current);
    }
}
