package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.parse.Json;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.FetchException;
import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.Page;
import ddns.wadosm.groomlet.source.ParseException;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.source.SourceAdapter;
import jakarta.inject.Singleton;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * olx.pl through the JSON its own search page loads ({@code /api/v1/offers}): category "biura i lokale - wynajem",
 * districts Mokotów and Ursynów, area range, newest first. No whole-city search: every OLX offer carries its district
 * (checked on 2026-11-23, all 357 of Warsaw), so it would only add offers of other districts. Every result already has the description, photos and position, and
 * all results fit in one or two requests, so single offers are never read: OLX's CDN refuses its per-offer endpoint
 * ({@code /api/v1/offers/<id>}) with 403 to clients like this one.
 */
@Singleton
public class OlxAdapter implements SourceAdapter {

    static final String ID = "olx";
    private static final String API = "https://www.olx.pl/api/v1/offers";
    private static final String SEARCH = API + "?offset=0&limit=50&category_id=127&region_id=2&city_id=17871&district_id=%d"
            + "&sort_by=created_at%%3Adesc&filter_float_m%%3Afrom=%d&filter_float_m%%3Ato=%d";
    private static final String PHOTO_SIZE = "1000x750";
    private static final String ACTIVE = "active";
    private static final int MAX_PAGES = 10;
    private static final Map<SearchScope, Integer> DISTRICTS = Map.of(SearchScope.MOKOTOW, 353, SearchScope.URSYNOW, 373);

    private final GroomletProperties properties;

    public OlxAdapter(GroomletProperties properties) {
        this.properties = properties;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "OLX";
    }

    @Override
    public List<SearchScope> scopes() {
        return List.of(SearchScope.MOKOTOW, SearchScope.URSYNOW);
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        List<Listing> listings = new ArrayList<>();
        Optional<String> url = Optional.of(SEARCH.formatted(DISTRICTS.get(scope), (int) Math.floor(properties.areaMin()),
                (int) Math.ceil(properties.areaMax())));
        for (int page = 0; page < MAX_PAGES && url.isPresent(); page++) {
            JsonNode response = Json.parse(Pages.search(fetcher, url.get()).body());
            JsonNode data = response.path("data");
            if (!data.isArray()) {
                throw new ParseException("olx: no data array in the response");
            }
            data.forEach(item -> listings.add(listing(item)));
            url = Json.text(response, "links", "next", "href").or(() -> Json.text(response, "links", "next"));
        }
        return listings;
    }

    Listing listing(JsonNode item) {
        Map<String, JsonNode> params = new LinkedHashMap<>();
        item.path("params").forEach(param -> params.put(param.path("key").asString(), param.path("value")));
        Map<String, String> attributes = new LinkedHashMap<>();
        item.path("params").forEach(param -> Json.text(param, "value", "label")
                .ifPresent(label -> attributes.put(param.path("name").asString(), label)));
        JsonNode map = item.path("map");
        Geo geo = map.has("lat")
                ? new Geo(map.path("lat").asDouble(), map.path("lon").asDouble(), map.path("show_detailed").asBoolean(false))
                : null;
        List<String> photos = StreamSupport.stream(item.path("photos").spliterator(), false)
                .map(photo -> photo.path("link").asString().replace("{width}x{height}", PHOTO_SIZE))
                .filter(link -> !link.isBlank()).toList();
        String address = Stream.of(Json.text(item, "location", "district", "name"), Json.text(item, "location", "city", "name"))
                .flatMap(Optional::stream).collect(Collectors.joining(", "));
        return Listing.builder()
                .source(ID)
                .externalId(item.path("id").asString())
                .url(item.path("url").asString())
                .title(Json.text(item, "title").orElse(null))
                .price(Optional.ofNullable(params.get("price")).flatMap(price -> Json.number(price, "value")).orElse(null))
                .area(Optional.ofNullable(params.get("m")).flatMap(area -> Json.number(area, "key")).orElse(null))
                .address(address)
                .geo(geo)
                .images(photos)
                .description(Texts.htmlToMarkdown(item.path("description").asString("")))
                .postedAt(Json.text(item, "created_time").flatMap(Pages::instant).orElse(null))
                .kind(OfferKind.OFFER)
                .complete(true)
                .active(ACTIVE.equals(item.path("status").asString(ACTIVE)))
                .attributes(attributes)
                .build();
    }

    @Override
    public boolean searchListsEverything() {
        return true;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(API + "/" + listing.externalId());
        if (page.gone()) {
            return new DetailResult.Gone("HTTP " + page.status());
        }
        if (!page.ok()) {
            throw new FetchException("HTTP " + page.status() + " for offer " + listing.externalId());
        }
        Listing current = listing(Json.parse(page.body()).path("data"));
        return current.active() ? new DetailResult.Found(current) : new DetailResult.Gone("status nieaktywne");
    }
}
