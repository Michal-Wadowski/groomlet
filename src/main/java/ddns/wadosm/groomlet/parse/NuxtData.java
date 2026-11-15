package ddns.wadosm.groomlet.parse;

import ddns.wadosm.groomlet.source.ParseException;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The state a Nuxt 3 page embeds in {@code <script id="__NUXT_DATA__">} (gratka.pl, morizon.pl). It is serialised with
 * "devalue": one flat array in which objects and arrays refer to other entries by index, and some entries are
 * wrappers like {@code ["ShallowReactive", 5]}. This turns it back into an ordinary tree.
 */
public final class NuxtData {

    private static final Set<String> WRAPPERS = Set.of("ShallowReactive", "Reactive", "Ref", "ShallowRef", "EmptyRef", "NuxtError");
    private static final String DATE = "Date";
    private static final String SET = "Set";
    private static final int MAX_DEPTH = 300;
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final JsonNode entries;
    private final Map<Integer, JsonNode> resolved = new HashMap<>();

    private NuxtData(JsonNode entries) {
        this.entries = entries;
    }

    public static JsonNode root(Document document) {
        Element script = document.getElementById("__NUXT_DATA__");
        if (script == null) {
            throw new ParseException("No __NUXT_DATA__ on the page");
        }
        return new NuxtData(Json.parse(script.data())).resolve(0, 0);
    }

    private JsonNode resolve(int index, int depth) {
        if (index < 0 || index >= entries.size() || depth > MAX_DEPTH) {
            return NODES.nullNode();
        }
        JsonNode cached = resolved.get(index);
        if (cached != null) {
            return cached;
        }
        JsonNode entry = entries.get(index);
        JsonNode result;
        if (entry.isArray()) {
            result = resolveArray(index, entry, depth);
        } else if (entry.isObject()) {
            ObjectNode object = NODES.objectNode();
            resolved.put(index, object);
            entry.properties().forEach(property -> object.set(property.getKey(), reference(property.getValue(), depth)));
            result = object;
        } else {
            result = entry;
        }
        resolved.put(index, result);
        return result;
    }

    private JsonNode resolveArray(int index, JsonNode entry, int depth) {
        if (!entry.isEmpty() && entry.get(0).isString()) {
            String tag = entry.get(0).asString();
            if (WRAPPERS.contains(tag)) {
                return entry.size() > 1 ? reference(entry.get(1), depth) : NODES.nullNode();
            }
            if (DATE.equals(tag)) {
                return entry.get(1);
            }
            if (SET.equals(tag)) {
                ArrayNode set = NODES.arrayNode();
                for (int i = 1; i < entry.size(); i++) {
                    set.add(reference(entry.get(i), depth));
                }
                return set;
            }
        }
        ArrayNode array = NODES.arrayNode();
        resolved.put(index, array);
        entry.forEach(item -> array.add(reference(item, depth)));
        return array;
    }

    private JsonNode reference(JsonNode value, int depth) {
        return value.isInt() ? resolve(value.asInt(), depth + 1) : value;
    }
}
