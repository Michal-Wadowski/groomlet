package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.parse.Json;
import ddns.wadosm.groomlet.parse.JsonLd;
import ddns.wadosm.groomlet.parse.NuxtData;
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
import org.jsoup.nodes.Document;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * gratka.pl and morizon.pl run on the same Nuxt platform (same data, same photo CDN): search results come from the
 * schema.org list, offers from {@code __NUXT_DATA__}. Both filter by area and sort by date themselves.
 */
public class NuxtPortalAdapter implements SourceAdapter {

    private static final Pattern OFFER_ID = Pattern.compile("(mzn\\d+|\\d+)/?$");
    private static final String PHOTO = "https://img1.staticmorizon.com.pl/thumb/%s/3x2_l:fill_and_crop/%s.jpg";
    private static final String PROPERTY_DETAILS = "property-details-";
    private static final String ADDED = "Data dodania";
    private static final int MAX_PAGES = 6;
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "/mokotow", SearchScope.URSYNOW, "/ursynow",
            SearchScope.WARSAW, "");
    private static final String PAGE = "&page=";

    private final String id;
    private final String label;
    private final String base;
    private final String searchTemplate;
    private final double areaMin;
    private final double areaMax;

    /**
     * @param searchTemplate search URL with placeholders: district path ("/mokotow", "" for the whole city), minimal area,
     *                       maximal area
     */
    public NuxtPortalAdapter(String id, String label, String base, String searchTemplate, double areaMin, double areaMax) {
        this.id = id;
        this.label = label;
        this.base = base;
        this.searchTemplate = searchTemplate;
        this.areaMin = areaMin;
        this.areaMax = areaMax;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            // Both portals answer 404 to an explicit "page=1"
            String url = searchTemplate.formatted(DISTRICTS.get(scope), (int) Math.floor(areaMin), (int) Math.ceil(areaMax)) + (page == 1 ? "" : PAGE + page);
            // A page past the last one is a 404
            Page result = page == 1 ? Pages.search(fetcher, url) : fetcher.get(url);
            if (result.gone()) {
                break;
            }
            List<Listing> found = searchPage(Pages.document(Pages.search(result)));
            int before = listings.size();
            found.forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            if (listings.size() == before) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    List<Listing> searchPage(Document document) {
        JsonNode product = JsonLd.first(document, "Product")
                .orElseThrow(() -> new ParseException(id + ": no schema.org Product list on the search page"));
        List<Listing> listings = new ArrayList<>();
        product.path("offers").path("offers").forEach(offer -> {
            String url = Pages.absolute(base, offer.path("url").asString());
            JsonNode place = offer.path("itemOffered");
            String address = Stream.of(Json.text(place, "address", "streetAddress"), Json.text(place, "address", "addressLocality"))
                    .flatMap(Optional::stream).collect(Collectors.joining(", "));
            listings.add(Listing.builder()
                    .source(id)
                    .externalId(offerId(url))
                    .url(url)
                    .title(Json.text(offer, "name").orElse(null))
                    .price(Json.number(offer, "price").orElse(null))
                    .area(Json.number(place, "floorSize", "value").orElse(null))
                    .address(address)
                    .images(JsonLd.strings(offer.get("image")))
                    .description(Json.text(place, "description").orElse(null))
                    .kind(OfferKind.OFFER)
                    .active(true)
                    .build());
        });
        return listings;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, base.replaceFirst("https://(www\\.)?", ""));
        if (gone.isPresent()) {
            return gone.get();
        }
        Optional<JsonNode> property = propertyData(Pages.document(page));
        if (property.isEmpty()) {
            return new DetailResult.Gone("brak danych ogłoszenia na stronie");
        }
        if (archived(property.get())) {
            return new DetailResult.Gone("ogłoszenie w archiwum");
        }
        return Pages.found(page, completed(listing, property.get()));
    }

    Optional<JsonNode> propertyData(Document document) {
        JsonNode data = NuxtData.root(document).path("data");
        Set<String> keys = new LinkedHashSet<>(data.propertyNames());
        return keys.stream().filter(key -> key.startsWith(PROPERTY_DETAILS)).findFirst()
                .map(key -> data.path(key).path("data").path("propertyData"))
                .filter(node -> node.isObject() && node.has("photos"));
    }

    Listing completed(Listing listing, JsonNode property) {
        JsonNode location = property.path("location");
        Optional<String> street = Json.text(location, "street");
        List<String> places = StreamSupport.stream(location.path("location").spliterator(), false)
                .map(JsonNode::asString).filter(name -> !name.isBlank()).toList();
        // Without a street the point is the centre of the neighbourhood
        Geo geo = Json.number(location, "map", "center", "latitude")
                .flatMap(lat -> Json.number(location, "map", "center", "longitude").map(lon -> new Geo(lat, lon, street.isPresent())))
                .orElse(null);
        List<String> photos = StreamSupport.stream(property.path("photos").spliterator(), false)
                .map(photo -> PHOTO.formatted(photo.path("id").asString(), photo.path("name").asString("zdjecie")))
                .toList();
        Map<String, String> attributes = new LinkedHashMap<>();
        Stream.of("detailedInformation", "buildingDetailedInformation", "offerDetailedInformation")
                .flatMap(group -> StreamSupport.stream(property.path(group).spliterator(), false))
                .forEach(row -> Json.text(row, "value").ifPresent(value -> attributes.put(row.path("label").asString(), value)));
        String address = Stream.concat(street.stream(), places.size() > 2 ? places.subList(2, places.size()).reversed().stream() : Stream.empty())
                .collect(Collectors.joining(", "));
        return listing.toBuilder()
                .title(Json.text(property, "title").orElse(listing.title()))
                .description(Texts.htmlToMarkdown(property.path("description").asString("")))
                .price(Json.number(property, "price", "amount").orElse(listing.price()))
                .area(Json.number(property, "area").orElse(listing.area()))
                .address(address.isBlank() ? listing.address() : address)
                .geo(geo)
                .images(photos.isEmpty() ? listing.images() : photos)
                .postedAt(Optional.ofNullable(attributes.get(ADDED)).flatMap(Pages::localDate).orElse(listing.postedAt()))
                .attributes(attributes)
                .complete(true)
                .build();
    }

    private static boolean archived(JsonNode property) {
        try {
            return Json.text(property, "dataLayer")
                    .map(Json::parse)
                    .map(layer -> layer.path("property").path("is_archived").asBoolean(false))
                    .orElse(false);
        } catch (JacksonException e) {
            return false;
        }
    }

    private String offerId(String url) {
        Matcher matcher = OFFER_ID.matcher(url);
        if (!matcher.find()) {
            throw new ParseException(id + ": no offer id in " + url);
        }
        return matcher.group(1);
    }
}
