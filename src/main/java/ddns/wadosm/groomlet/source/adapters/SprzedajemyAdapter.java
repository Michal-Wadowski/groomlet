package ddns.wadosm.groomlet.source.adapters;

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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * sprzedajemy.pl, HTML, 30 offers per page, no area filter. Offers carry no position.
 */
@Singleton
public class SprzedajemyAdapter implements SourceAdapter {

    static final String ID = "sprzedajemy";
    private static final String BASE = "https://sprzedajemy.pl";
    private static final String SEARCH = BASE + "/warszawa%s/nieruchomosci/lokale-uzytkowe/wynajem";
    private static final Map<SearchScope, String> DISTRICTS = Map.of(SearchScope.MOKOTOW, "/mokotow", SearchScope.URSYNOW, "/ursynow",
            SearchScope.WARSAW, "");
    private static final String OFFSET = "?offset=";
    private static final int PAGE_SIZE = 30;
    private static final Pattern OFFER_ID = Pattern.compile("nr(\\d+)");
    private static final Pattern THUMB_SIZE = Pattern.compile("/\\d+x\\d+c/");
    private static final String LARGE_THUMB = "/1000x901c/";
    private static final int MAX_PAGES = 8;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Sprzedajemy";
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        String search = SEARCH.formatted(DISTRICTS.get(scope));
        Map<String, Listing> listings = new LinkedHashMap<>();
        for (int page = 0; page < MAX_PAGES; page++) {
            Document document = Pages.document(Pages.search(fetcher, page == 0 ? search : search + OFFSET + page * PAGE_SIZE));
            int before = listings.size();
            searchPage(document).forEach(listing -> listings.putIfAbsent(listing.externalId(), listing));
            if (listings.size() == before || document.selectFirst("a[href*=offset=" + (page + 1) * PAGE_SIZE + "]") == null) {
                break;
            }
        }
        return List.copyOf(listings.values());
    }

    List<Listing> searchPage(Document document) {
        if (document.selectFirst("script[type=application/ld+json]") == null) {
            throw new ParseException("sprzedajemy: unexpected search page");
        }
        List<Listing> listings = new ArrayList<>();
        for (Element card : document.select("article.element")) {
            Element link = card.selectFirst("h2.title a.offerLink");
            if (link == null) {
                continue;
            }
            Matcher id = OFFER_ID.matcher(link.attr("href"));
            if (!id.find()) {
                continue;
            }
            Optional<Double> area = card.select(".attribute").eachText().stream()
                    .filter(text -> text.startsWith("Pow")).findFirst().flatMap(Texts::number);
            Element price = card.selectFirst(".price");
            Element image = card.selectFirst("img");
            Element time = card.selectFirst("time[datetime]");
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(id.group(1))
                    .url(Pages.absolute(BASE, link.attr("href")))
                    .title(link.text())
                    .price(price == null ? null : Texts.number(price.text()).orElse(null))
                    .area(area.orElse(null))
                    .address(card.select(".location").text())
                    .images(image == null ? List.of() : List.of(THUMB_SIZE.matcher(image.attr("abs:src")).replaceFirst(LARGE_THUMB)))
                    .postedAt(time == null ? null : Pages.localDate(time.attr("datetime")).orElse(null))
                    .kind(OfferKind.OFFER)
                    .active(true)
                    .build());
        }
        return listings;
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, "nr" + listing.externalId());
        if (gone.isPresent()) {
            return gone.get();
        }
        Document document = Pages.document(page);
        Element description = document.selectFirst(".offerDescription");
        if (description == null) {
            return new DetailResult.Gone("brak opisu na stronie ogłoszenia");
        }
        List<String> images = document.select("img[src*=img-sprzedajemy.pl], a[href*=img-sprzedajemy.pl], [data-src*=img-sprzedajemy.pl]")
                .stream()
                .map(element -> element.hasAttr("data-src") ? element.attr("abs:data-src")
                        : element.hasAttr("src") ? element.attr("abs:src") : element.attr("abs:href"))
                .filter(url -> url.contains(LARGE_THUMB))
                .distinct().toList();
        return Pages.found(page, listing.toBuilder()
                .description(Texts.htmlToMarkdown(description.html()))
                .images(images.isEmpty() ? listing.images() : images)
                .complete(true)
                .build());
    }
}
