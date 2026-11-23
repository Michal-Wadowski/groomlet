package ddns.wadosm.groomlet.source.adapters;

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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * lento.pl, HTML. The district lists have no area filter and mixes in promoted ads from all over Poland, which are
 * dropped by their location. The pin on the offer map is the district, not the address, so it is not precise.
 */
@Singleton
public class LentoAdapter implements SourceAdapter {

    static final String ID = "lento";
    private static final String SEARCH = "https://warszawa.lento.pl/nieruchomosci/biura-i-lokale/do-wynajecia.html";
    private static final String PAGE = "page=";
    private static final String WARSAW = "warszawa";
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "mokotow", SearchScope.URSYNOW, "ursynow");
    private static final String AREA_UNIT = "m2";
    private static final int MAX_PAGES = 8;
    private static final Pattern ORIGINAL_PHOTO = Pattern.compile("https://st-lento\\.pl/adpics/original/[^\"\\s]+\\.jpg");

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Lento";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        Optional<String> district = Optional.ofNullable(DISTRICTS.get(scope));
        String search = district.map(slug -> SEARCH + "?d=" + slug).orElse(SEARCH);
        String pageSeparator = district.isPresent() ? "&" : "?";
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            Document document = Pages.document(Pages.search(fetcher, page == 1 ? search : search + pageSeparator + PAGE + page));
            int before = listings.size();
            searchPage(document, scope).forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            if (listings.size() == before || document.selectFirst("a[href$=page=" + (page + 1) + "]") == null) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    /**
     * Rows of the scope only: the list mixes in promoted ads from all over Poland ("Cała Polska") and other districts.
     */
    List<Listing> searchPage(Document document, SearchScope scope) {
        String wanted = DISTRICTS.getOrDefault(scope, WARSAW);
        if (document.selectFirst("div.tablelist-tr") == null) {
            throw new ParseException("lento: no result rows on the search page");
        }
        List<Listing> listings = new ArrayList<>();
        for (Element row : document.select("div.tablelist-tr[data-id]")) {
            Element title = row.selectFirst("a.title-list-item");
            Element location = row.selectFirst(".mark-pointer");
            if (title == null || location == null || !Texts.normalize(location.text()).startsWith(WARSAW)
                    || !Texts.normalize(location.text()).contains(wanted)) {
                continue;
            }
            Optional<Double> area = row.select(".list-atrr-item-tab").eachText().stream()
                    .filter(text -> text.endsWith(AREA_UNIT)).findFirst().flatMap(Texts::number);
            Element price = row.selectFirst(".price-list-item");
            Element image = row.selectFirst(".thumb-list img[data-src], .thumb-list img[src]");
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(row.attr("data-id"))
                    .url(title.attr("abs:href"))
                    .title(title.text())
                    .price(price == null ? null : Texts.number(price.text()).orElse(null))
                    .area(area.orElse(null))
                    .address(location.text())
                    .images(image == null ? List.of() : List.of(image.attr(image.hasAttr("data-src") ? "abs:data-src" : "abs:src")
                            .replace("/middle/", "/original/")))
                    .kind(OfferKind.OFFER)
                    .active(true)
                    .build());
        }
        return listings;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, listing.externalId());
        if (gone.isPresent()) {
            return gone.get();
        }
        Document document = Pages.document(page);
        Optional<JsonNode> estate = JsonLd.first(document, "RealEstateListing");
        if (estate.isEmpty()) {
            return new DetailResult.Gone("brak danych ogłoszenia na stronie");
        }
        return Pages.found(page, completed(listing, document, estate.get()));
    }

    Listing completed(Listing listing, Document document, JsonNode estate) {
        Element map = document.selectFirst("[data-lat][data-lng]");
        Geo geo = map == null ? null : Texts.number(map.attr("data-lat"))
                .flatMap(lat -> Texts.number(map.attr("data-lng")).map(lon -> new Geo(lat, lon, false))).orElse(null);
        // The first photo is a <picture>, the others are lazy-loaded; photos of similar ads are thumbnails only
        Matcher photos = ORIGINAL_PHOTO.matcher(document.html());
        Set<String> found = new LinkedHashSet<>();
        while (photos.find()) {
            found.add(photos.group());
        }
        List<String> images = List.copyOf(found);
        return listing.toBuilder()
                .title(Json.text(estate, "name").orElse(listing.title()))
                .description(Json.text(estate, "description").map(Texts::tidy).orElse(listing.description()))
                .postedAt(Json.text(estate, "datePosted").flatMap(Pages::localDate).orElse(listing.postedAt()))
                .geo(geo)
                .images(images.isEmpty() ? listing.images() : images)
                .complete(true)
                .build();
    }
}
