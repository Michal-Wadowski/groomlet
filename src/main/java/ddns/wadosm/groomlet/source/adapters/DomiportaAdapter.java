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

/**
 * domiporta.pl: HTML search cards (district Mokotów, area range as query parameters), offer pages with schema.org
 * (photos, date) and microdata for the position.
 */
@Singleton
public class DomiportaAdapter implements SourceAdapter {

    static final String ID = "domiporta";
    private static final String BASE = "https://www.domiporta.pl";
    private static final String SEARCH = BASE + "/lokal-uzytkowy/wynajme/mazowieckie/warszawa%s?Surface.From=%d&Surface.To=%d&PageNumber=%d";
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "/mokotow", SearchScope.URSYNOW, "/ursynow",
            SearchScope.WARSAW, "");
    private static final int MAX_PAGES = 6;

    private final GroomletProperties properties;

    public DomiportaAdapter(GroomletProperties properties) {
        this.properties = properties;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Domiporta";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            String url = SEARCH.formatted(DISTRICTS.get(scope), (int) Math.floor(properties.areaMin()), (int) Math.ceil(properties.areaMax()), page);
            Document document = Pages.document(Pages.search(fetcher, url));
            int before = listings.size();
            searchPage(document).forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            if (listings.size() == before || document.selectFirst("a[href*=PageNumber=" + (page + 1) + "]") == null) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    List<Listing> searchPage(Document document) {
        if (document.selectFirst(".listing") == null) {
            throw new ParseException("domiporta: no .listing on the search page");
        }
        List<Listing> listings = new ArrayList<>();
        for (Element card : document.select("article.sneakpeak[data-detail-id]")) {
            Element title = card.selectFirst("a.sneakpeak__title");
            if (title == null) {
                continue;
            }
            Element area = card.selectFirst(".sneakpeak__details_item--area");
            Element price = card.selectFirst(".sneakpeak__price .sneakpeak__price_value");
            Element image = card.selectFirst("img.sneakpeak__picture_cover");
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(card.attr("data-detail-id"))
                    .url(Pages.absolute(BASE, title.attr("href")))
                    .title(title.attr("title"))
                    .price(price == null ? null : Texts.number(price.ownText()).orElse(null))
                    .area(area == null ? null : Texts.number(area.ownText()).orElse(null))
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
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, "/nieruchomosci/");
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
        Optional<Double> lat = Optional.ofNullable(document.selectFirst("meta[itemprop=latitude]")).flatMap(meta -> Texts.number(meta.attr("content")));
        Optional<Double> lon = Optional.ofNullable(document.selectFirst("meta[itemprop=longitude]")).flatMap(meta -> Texts.number(meta.attr("content")));
        Geo geo = lat.flatMap(latitude -> lon.map(longitude -> new Geo(latitude, longitude, true))).orElse(null);
        Element description = document.selectFirst(".description__panel");
        List<String> images = JsonLd.strings(estate.get("image"));
        String name = Json.text(estate, "name").orElse(listing.title());
        int colon = name.lastIndexOf(':');
        return listing.toBuilder()
                .title(colon > 0 ? name.substring(0, colon) : name)
                .address(colon > 0 ? name.substring(colon + 1).strip() : listing.address())
                .description(description != null ? Texts.htmlToMarkdown(description.html()) : Json.text(estate, "description").orElse(null))
                .postedAt(Json.text(estate, "datePosted").flatMap(Pages::localDate).orElse(listing.postedAt()))
                .geo(geo)
                .images(images.isEmpty() ? listing.images() : images)
                .complete(true)
                .build();
    }
}
