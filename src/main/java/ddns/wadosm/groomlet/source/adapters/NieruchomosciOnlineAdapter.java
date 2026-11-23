package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.GroomletProperties;
import ddns.wadosm.groomlet.parse.Json;
import ddns.wadosm.groomlet.parse.JsonLd;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * nieruchomosci-online.pl: the search (district Mokotów, area range in the comma-separated query) lists its offers as
 * schema.org; an offer page has the photos and position as schema.org and the description in HTML.
 */
@Singleton
public class NieruchomosciOnlineAdapter implements SourceAdapter {

    static final String ID = "nieruchomosci-online";
    private static final String SEARCH = "https://www.nieruchomosci-online.pl/szukaj.html"
            + "?3,lokal-uzytkowy,wynajem,,Warszawa:20571,%s,,,,%d-%d";
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "Mokot%C3%B3w", SearchScope.URSYNOW, "Ursyn%C3%B3w",
            SearchScope.WARSAW, "");
    private static final String PAGE = "&p=";
    private static final Pattern OFFER_ID = Pattern.compile("/(\\d+)\\.html");
    private static final String OUT_OF_STOCK = "OutOfStock";
    private static final Pattern TOTAL = Pattern.compile("Zobacz (\\d+)");
    private static final int MAX_PAGES = 6;

    private final GroomletProperties properties;

    public NieruchomosciOnlineAdapter(GroomletProperties properties) {
        this.properties = properties;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Nieruchomości-online";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        String search = SEARCH.formatted(DISTRICTS.get(scope), (int) Math.floor(properties.areaMin()), (int) Math.ceil(properties.areaMax()));
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            Document document = Pages.document(Pages.search(fetcher, page == 1 ? search : search + PAGE + page));
            int before = listings.size();
            searchPage(document).forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            // Pages past the last one are not empty: they show offers from elsewhere
            int total = total(document).orElse(listings.size());
            if (listings.size() == before || listings.size() >= total) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    static Optional<Integer> total(Document document) {
        return JsonLd.first(document, "CollectionPage").flatMap(page -> Json.text(page, "description"))
                .map(TOTAL::matcher).filter(Matcher::find).map(matcher -> Integer.parseInt(matcher.group(1)));
    }

    List<Listing> searchPage(Document document) {
        JsonNode collection = JsonLd.first(document, "CollectionPage")
                .orElseThrow(() -> new ParseException("nieruchomosci-online: no CollectionPage on the search page"));
        List<Listing> listings = new ArrayList<>();
        collection.path("mainEntity").path("offers").forEach(aggregate -> aggregate.path("offers").forEach(offer -> {
            String url = offer.path("url").asString();
            Matcher matcher = OFFER_ID.matcher(url);
            if (!matcher.find()) {
                return;
            }
            JsonNode place = offer.path("itemOffered");
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(matcher.group(1))
                    .url(url)
                    .price(Json.number(offer, "price").orElse(null))
                    .area(Json.number(place, "floorSize", "value").orElse(null))
                    .address(Json.text(place, "address", "streetAddress").orElse(null))
                    .images(JsonLd.strings(offer.get("image")))
                    .description(Json.text(place, "description").orElse(null))
                    .kind(OfferKind.OFFER)
                    .active(!OUT_OF_STOCK.equals(offer.path("availability").asString()))
                    .build());
        }));
        return listings;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, ".html");
        if (gone.isPresent()) {
            return gone.get();
        }
        Document document = Pages.document(page);
        Optional<JsonNode> estate = JsonLd.blocks(document).stream().filter(block -> block.has("geo") || block.has("offers") && block.has("image"))
                .findFirst();
        if (estate.isEmpty()) {
            return new DetailResult.Gone("brak danych ogłoszenia na stronie");
        }
        boolean outOfStock = estate.get().path("offers").path(0).path("availability").asString().endsWith(OUT_OF_STOCK);
        return outOfStock ? new DetailResult.Gone("oferta nieaktualna") : Pages.found(page, completed(listing, document, estate.get()));
    }

    Listing completed(Listing listing, Document document, JsonNode estate) {
        Geo geo = Json.number(estate, "geo", "latitude")
                .flatMap(lat -> Json.number(estate, "geo", "longitude").map(lon -> new Geo(lat, lon, !Texts.isBlank(listing.address()))))
                .orElse(null);
        Element description = Optional.ofNullable(document.selectFirst("#boxCustomDesc .estate-desc-more"))
                .orElse(document.selectFirst("#boxCustomDesc"));
        List<String> images = JsonLd.strings(estate.get("image"));
        String place = Json.text(estate, "address", "addressLocality").orElse("");
        return listing.toBuilder()
                .title(Json.text(estate, "name").orElse(listing.title()))
                .description(description != null ? Texts.htmlToMarkdown(description.html()) : listing.description())
                .geo(geo)
                .address(Texts.isBlank(listing.address()) ? place : listing.address())
                .images(images.isEmpty() ? listing.images() : images)
                .complete(true)
                .build();
    }
}
