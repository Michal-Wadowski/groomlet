package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.source.Listing;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/** A listing from its stored JSON (MongoDB export, labelled fixture): only the fields the fact rules read. */
final class ListingJson {

    private ListingJson() {
    }

    static Listing of(JsonNode node) {
        Map<String, String> attributes = new LinkedHashMap<>();
        node.path("attributes").properties().forEach(entry -> attributes.put(entry.getKey(), entry.getValue().asString()));
        return Listing.builder().source(node.path("source").asString()).externalId(node.path("externalId").asString())
                .url(node.path("url").asString()).title(text(node, "title")).address(text(node, "address"))
                .description(text(node, "description")).attributes(attributes).pageText(text(node, "pageText")).build();
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).isString() ? node.path(field).asString() : null;
    }
}
