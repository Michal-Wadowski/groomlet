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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * adresowo.pl, plain HTML. The Mokotów list cannot be filtered by area, so all its pages are read (a few dozen
 * offers) and the crawl filters. Offer pages show only the first photo without logging in.
 */
@Singleton
public class AdresowoAdapter implements SourceAdapter {

    static final String ID = "adresowo";
    private static final String BASE = "https://adresowo.pl";
    private static final String SEARCH = BASE + "/nieruchomosci-komercyjne-wynajem/warszawa/";
    /** Adresowo's own district slugs; the page suffix goes after them ("mokotow-u/_l2"). */
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "mokotow-u/", SearchScope.URSYNOW, "ursynow-Q/",
            SearchScope.WARSAW, "");
    private static final String PAGE_SUFFIX = "_l";
    private static final int MAX_PAGES = 8;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Adresowo";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        String search = SEARCH + DISTRICTS.get(scope);
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            Document document = Pages.document(Pages.search(fetcher, page == 1 ? search : search + PAGE_SUFFIX + page));
            int before = listings.size();
            searchPage(document).forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            if (listings.size() == before || document.selectFirst("a[href$=" + PAGE_SUFFIX + (page + 1) + "]") == null) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    List<Listing> searchPage(Document document) {
        if (document.getElementById("offer-list-results") == null) {
            throw new ParseException("adresowo: no #offer-list-results on the search page");
        }
        List<Listing> listings = new ArrayList<>();
        for (Element card : document.select("#offer-list-results > div[data-offer-card]")) {
            Element link = card.selectFirst("a[data-track=offer-link]");
            if (link == null) {
                continue;
            }
            List<String> values = card.select("p.flex-auto").eachText();
            Element image = card.selectFirst("picture img");
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(card.attr("data-id"))
                    .url(Pages.absolute(BASE, link.attr("href")))
                    .title(link.select("span.line-clamp-1").eachText().stream().collect(Collectors.joining(", ")))
                    .price(values.isEmpty() ? null : Texts.number(values.get(0)).orElse(null))
                    .area(values.size() < 2 ? null : Texts.number(values.get(1)).orElse(null))
                    .address(link.select("span.line-clamp-1").eachText().stream().collect(Collectors.joining(", ")))
                    .images(image == null ? List.of() : List.of(image.attr("abs:src")))
                    .kind(OfferKind.OFFER)
                    .active(true)
                    .build());
        }
        return listings;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, "/o/");
        if (gone.isPresent()) {
            return gone.get();
        }
        return Pages.found(page, completed(listing, Pages.document(page)));
    }

    Listing completed(Listing listing, Document document) {
        Optional<JsonNode> place = JsonLd.blocks(document).stream()
                .filter(block -> JsonLd.hasType(block, "Place") && block.has("geo")).findFirst();
        Geo geo = place.flatMap(node -> Json.number(node, "geo", "latitude")
                        .flatMap(lat -> Json.number(node, "geo", "longitude").map(lon -> new Geo(lat, lon, true))))
                .orElse(null);
        Element description = document.getElementById("description");
        List<String> images = document.select(".swiper-container-showcase img").eachAttr("abs:src").stream()
                .filter(src -> !src.isBlank()).distinct().toList();
        return listing.toBuilder()
                .title(place.flatMap(node -> Json.text(node, "name")).orElse(listing.title()))
                .description(description != null ? Texts.htmlToMarkdown(description.html())
                        : place.flatMap(node -> Json.text(node, "description")).orElse(null))
                .address(place.flatMap(node -> Json.text(node, "address", "streetAddress")).orElse(listing.address()))
                .geo(geo)
                .images(images.isEmpty() ? listing.images() : images)
                .complete(true)
                .build();
    }
}
