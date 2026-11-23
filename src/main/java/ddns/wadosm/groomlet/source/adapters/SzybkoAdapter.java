package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.parse.Json;
import ddns.wadosm.groomlet.parse.JsonLd;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.Fetcher;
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
 * szybko.pl, HTML. Cards show the price and the price per m² but not the area, so the area is their ratio until the
 * offer page (whose schema.org name ends with the area) gives it.
 */
@Singleton
public class SzybkoAdapter implements SourceAdapter {

    static final String ID = "szybko";
    private static final String BASE = "https://szybko.pl";
    private static final String SEARCH = BASE + "/l/na-wynajem/nieruchomosci-komercyjne+lokal-uslugowy/Warszawa";
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "+Mokot%C3%B3w", SearchScope.URSYNOW, "+Ursyn%C3%B3w",
            SearchScope.WARSAW, "");
    private static final String PAGE = "?strona=";
    private static final Pattern AREA_IN_NAME = Pattern.compile("([\\d.,]+)\\s*m2\\s*$");
    private static final String PLACEHOLDER = "no_photo";
    private static final int MAX_PAGES = 5;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Szybko";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        String search = SEARCH + DISTRICTS.get(scope);
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            Document document = Pages.document(Pages.search(fetcher, page == 1 ? search : search + PAGE + page));
            int before = listings.size();
            searchPage(document).forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            if (listings.size() == before || document.selectFirst("a[href*=strona=" + (page + 1) + "]") == null) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    List<Listing> searchPage(Document document) {
        if (document.selectFirst("[itemtype=https://schema.org/ListItem], .listing-item") == null && document.selectFirst("body") == null) {
            throw new ParseException("szybko: unexpected search page");
        }
        List<Listing> listings = new ArrayList<>();
        for (Element card : document.select("div.listing-item[data-assetid]")) {
            Element link = card.selectFirst("a.listing-title-heading");
            Element price = card.selectFirst(".listing-price");
            if (link == null || price == null) {
                continue;
            }
            Optional<Double> total = Texts.number(price.ownText());
            Optional<Double> perMeter = Optional.ofNullable(price.selectFirst("i")).flatMap(unit -> Texts.number(unit.ownText()));
            Optional<Double> area = total.flatMap(value -> perMeter.filter(rate -> rate > 0).map(rate -> (double) Math.round(value / rate)));
            Element description = card.selectFirst("[itemprop=description]");
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(card.attr("data-assetid"))
                    .url(Pages.absolute(BASE, link.attr("href")))
                    .title(link.text())
                    .price(total.orElse(null))
                    .area(area.orElse(null))
                    .address(card.select(".listing-address").text())
                    .description(description == null ? null : description.text())
                    .images(List.of())
                    .kind(OfferKind.OFFER)
                    .active(true)
                    .build());
        }
        return listings;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, "oferta-" + listing.externalId());
        if (gone.isPresent()) {
            return gone.get();
        }
        Document document = Pages.document(page);
        Optional<JsonNode> estate = JsonLd.first(document, "Product");
        if (estate.isEmpty()) {
            return new DetailResult.Gone("brak danych ogłoszenia na stronie");
        }
        Optional<Double> area = Json.text(estate.get(), "offers", "name").map(String::strip).map(AREA_IN_NAME::matcher)
                .filter(Matcher::find).flatMap(matcher -> Texts.number(matcher.group(1)));
        List<String> images = document.select("img[data-src*=cdn.szybko.pl], img[src*=cdn.szybko.pl]").stream()
                .map(image -> image.hasAttr("data-src") ? image.attr("abs:data-src") : image.attr("abs:src"))
                .filter(url -> !url.contains("/images/") && !url.contains(PLACEHOLDER))
                .distinct().toList();
        return Pages.found(page, listing.toBuilder()
                .title(Json.text(estate.get(), "name").map(Texts::tidy).map(name -> name.replace("\n", " ")).orElse(listing.title()))
                .description(Json.text(estate.get(), "description").map(Texts::tidy).orElse(listing.description()))
                .area(area.orElse(listing.area()))
                .images(images)
                .complete(true)
                .build());
    }
}
