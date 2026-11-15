package ddns.wadosm.groomlet.parse;

import org.jsoup.nodes.Document;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

/**
 * schema.org blocks of a page ({@code <script type="application/ld+json">}), with {@code @graph} flattened.
 */
public final class JsonLd {

    private static final String GRAPH = "@graph";
    private static final String TYPE = "@type";

    private JsonLd() {
    }

    public static List<JsonNode> blocks(Document document) {
        List<JsonNode> blocks = new ArrayList<>();
        document.select("script[type=application/ld+json]").forEach(script -> {
            try {
                JsonNode root = Json.parse(script.data());
                List<JsonNode> roots = root.isArray() ? StreamSupport.stream(root.spliterator(), false).toList() : List.of(root);
                roots.forEach(node -> {
                    if (node.has(GRAPH)) {
                        node.get(GRAPH).forEach(blocks::add);
                    } else {
                        blocks.add(node);
                    }
                });
            } catch (JacksonException e) {
                // a broken block of one portal's markup does not hide the others
            }
        });
        return blocks;
    }

    /**
     * The first block whose {@code @type} is (or contains) one of the given types.
     */
    public static Optional<JsonNode> first(Document document, String... types) {
        return blocks(document).stream().filter(block -> hasType(block, types)).findFirst();
    }

    public static boolean hasType(JsonNode block, String... types) {
        JsonNode type = block.get(TYPE);
        if (type == null) {
            return false;
        }
        List<String> values = type.isArray()
                ? StreamSupport.stream(type.spliterator(), false).map(JsonNode::asString).toList()
                : List.of(type.asString());
        return values.stream().anyMatch(value -> List.of(types).stream().anyMatch(value::endsWith));
    }

    /**
     * A string or an array of strings (schema.org "image" is either).
     */
    public static List<String> strings(JsonNode node) {
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (node.isArray()) {
            return StreamSupport.stream(node.spliterator(), false)
                    .map(item -> item.isObject() ? item.path("url").asString() : item.asString())
                    .filter(value -> !value.isBlank()).toList();
        }
        if (node.isObject()) {
            return Json.text(node, "url").map(List::of).orElse(List.of());
        }
        return List.of(node.asString());
    }
}
