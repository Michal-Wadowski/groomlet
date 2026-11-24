package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.parse.Json;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.Page;
import ddns.wadosm.groomlet.source.ParseException;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.source.SourceAdapter;
import jakarta.inject.Singleton;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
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
 * otodom.pl, a Next.js site: search results and offers are in {@code __NEXT_DATA__}. The search filters by area and
 * sorts by date itself. Results lack the description and coordinates, so each offer page is read once.
 */
@Singleton
public class OtodomAdapter implements SourceAdapter {

    static final String ID = "otodom";
    private static final String BASE = "https://www.otodom.pl";
    private static final String SEARCH = BASE + "/pl/wyniki/wynajem/lokal,biuro/mazowieckie/warszawa/warszawa/warszawa%s"
            + "?areaMin=%d&areaMax=%d&by=LATEST&direction=DESC&limit=72&page=%d";
    private static final String OFFER = BASE + "/pl/oferta/";
    private static final String ACTIVE = "active";
    private static final int MAX_PAGES = 6;
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "/mokotow", SearchScope.URSYNOW, "/ursynow",
            SearchScope.WARSAW, "");

    private final GroomletProperties properties;

    public OtodomAdapter(GroomletProperties properties) {
        this.properties = properties;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Otodom";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        List<Listing> listings = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            String url = SEARCH.formatted(DISTRICTS.get(scope), (int) Math.floor(properties.areaMin()), (int) Math.ceil(properties.areaMax()), page);
            JsonNode searchAds = nextData(Pages.document(Pages.search(fetcher, url)))
                    .path("props").path("pageProps").path("data").path("searchAds");
            if (searchAds.isMissingNode()) {
                throw new ParseException("otodom: no searchAds in __NEXT_DATA__");
            }
            searchAds.path("items").forEach(item -> listings.add(listing(item)));
            if (page >= searchAds.path("pagination").path("totalPages").asInt(1)) {
                break;
            }
        }
        return listings;
    }

    /** Photo URLs: "large" or "medium" in search results and older offer pages, "url" in newer offer pages. */
    private static List<String> images(JsonNode node) {
        return StreamSupport.stream(node.path("images").spliterator(), false)
                .map(image -> Json.text(image, "large").or(() -> Json.text(image, "medium")).or(() -> Json.text(image, "url")).orElse(""))
                .filter(url -> !url.isEmpty()).toList();
    }

    Listing listing(JsonNode item) {
        List<String> images = images(item);
        return Listing.builder()
                .source(ID)
                .externalId(item.path("id").asString())
                .url(OFFER + item.path("slug").asString())
                .title(Json.text(item, "title").orElse(null))
                .price(Json.number(item, "totalPrice", "value").orElse(null))
                .area(Json.number(item, "areaInSquareMeters").orElse(null))
                .address(Json.text(item, "location", "address", "street", "name").orElse(null))
                .images(images)
                .postedAt(Json.text(item, "createdAtFirst").or(() -> Json.text(item, "dateCreated")).flatMap(Pages::instant).orElse(null))
                .kind(OfferKind.OFFER)
                .active(true)
                .build();
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, "/oferta/");
        if (gone.isPresent()) {
            return gone.get();
        }
        JsonNode ad = nextData(Pages.document(page)).path("props").path("pageProps").path("ad");
        if (ad.isMissingNode() || ad.isNull()) {
            return new DetailResult.Gone("brak ogłoszenia na stronie");
        }
        String status = Json.text(ad, "status").orElse(ACTIVE);
        if (!ACTIVE.equals(status)) {
            return new DetailResult.Gone("status " + status);
        }
        return Pages.found(page, completed(listing, ad));
    }

    Listing completed(Listing listing, JsonNode ad) {
        List<String> images = images(ad);
        JsonNode location = ad.path("location");
        Geo geo = Json.number(location, "coordinates", "latitude")
                .flatMap(lat -> Json.number(location, "coordinates", "longitude")
                        .map(lon -> new Geo(lat, lon, location.path("mapDetails").path("radius").asInt(0) == 0)))
                .orElse(null);
        List<String> places = StreamSupport.stream(location.path("reverseGeocoding").path("locations").spliterator(), false)
                .map(place -> place.path("name").asString()).filter(name -> !name.isBlank()).toList();
        Map<String, String> attributes = new LinkedHashMap<>();
        ad.path("characteristics").forEach(characteristic -> Json.text(characteristic, "localizedValue")
                .ifPresent(value -> attributes.put(characteristic.path("key").asString(), value)));
        attributes.put("lokalizacja", String.join(", ", places));
        String address = Stream.of(listing.address(), places.isEmpty() ? null : places.getLast())
                .filter(part -> !Texts.isBlank(part)).collect(Collectors.joining(", "));
        return listing.toBuilder()
                .title(Json.text(ad, "title").orElse(listing.title()))
                .description(Texts.htmlToMarkdown(ad.path("description").asString("")))
                .images(images.isEmpty() ? listing.images() : images)
                .geo(geo)
                .address(address)
                .attributes(attributes)
                .complete(true)
                .build();
    }

    static JsonNode nextData(Document document) {
        Element script = document.getElementById("__NEXT_DATA__");
        if (script == null) {
            throw new ParseException("otodom: no __NEXT_DATA__ on the page");
        }
        return Json.parse(script.data());
    }
}
