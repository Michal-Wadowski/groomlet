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
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * szybko.pl, HTML. Cards show the price and the price per m² but not the area, so the area is their ratio until the
 * offer page (whose schema.org name ends with the area) gives it. The offer page's schema.org description is cut to a
 * short teaser: the full one is the page's "show more" block, and the details list ("Piętro: parter / 4") its
 * parameters.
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
    /** The offer's own photos (the page also shows similar offers'): signed, the asset id in groups of three digits. */
    private static final String PHOTO = "https://mediaproxy\\.szybko\\.pl/1180x600/photo/asset/%s/[0-9a-f]+\\.jpg\\?signature=[0-9a-f]+";
    private static final String ASSET_ID_DIGITS = "%09d";
    private static final int ASSET_ID_GROUP = 3;
    private static final int MAX_PAGES = 5;
    /** The full description, without the portal's green "offer is current" banner and its "show more" link. */
    private static final String DESCRIPTION = "div.show-more";
    private static final String NOT_DESCRIPTION = "p[style*=green], a.show-more-button";
    private static final String DETAILS = "ul.property-features li:has(span)";
    private static final Set<String> NOT_DETAILS = Set.of("Numer ogłoszenia w Szybko.pl", "Numer oferty w agencji", "Data publikacji");
    private static final String LABEL_END = ":";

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
        List<String> images = photos(page.body(), listing.externalId());
        Optional<String> description = Optional.ofNullable(document.selectFirst(DESCRIPTION)).map(block -> {
            Element copy = block.clone();
            copy.select(NOT_DESCRIPTION).remove();
            return Texts.htmlToMarkdown(copy.html());
        }).filter(text -> !text.isBlank());
        return Pages.found(page, listing.toBuilder()
                .title(Json.text(estate.get(), "name").map(Texts::tidy).map(name -> name.replace("\n", " ")).orElse(listing.title()))
                .description(description.or(() -> Json.text(estate.get(), "description").map(Texts::tidy)).orElse(listing.description()))
                .attributes(details(document))
                .area(area.orElse(listing.area()))
                .images(images)
                .complete(true)
                .build());
    }

    private static List<String> photos(String html, String externalId) {
        if (!externalId.chars().allMatch(Character::isDigit)) {
            return List.of();
        }
        String digits = ASSET_ID_DIGITS.formatted(Long.parseLong(externalId));
        String path = String.join("/", digits.substring(0, ASSET_ID_GROUP), digits.substring(ASSET_ID_GROUP, 2 * ASSET_ID_GROUP),
                digits.substring(2 * ASSET_ID_GROUP));
        return Pattern.compile(PHOTO.formatted(path)).matcher(html).results().map(MatchResult::group).distinct().toList();
    }

    private static Map<String, String> details(Document document) {
        Map<String, String> details = new LinkedHashMap<>();
        for (Element item : document.select(DETAILS)) {
            String label = Texts.tidy(item.ownText());
            label = label.endsWith(LABEL_END) ? label.substring(0, label.length() - LABEL_END.length()).strip() : label;
            String value = Texts.tidy(item.selectFirst("span").text());
            if (!label.isEmpty() && !value.isEmpty() && !NOT_DETAILS.contains(label)) {
                details.put(label, value);
            }
        }
        return details;
    }
}
