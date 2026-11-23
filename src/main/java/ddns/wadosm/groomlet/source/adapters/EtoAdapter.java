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
import ddns.wadosm.groomlet.zone.SearchZone;
import jakarta.inject.Singleton;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The city's electronic notice board (eto.um.warszawa.pl), category "najem": premises lists and tenders of every
 * district. Kept are the notices that name Mokotów, Ursynów or a street of Służew/Ksawerów, except garages, parking places and
 * renewals for the current tenant. ZGN Mokotów publishes its tenders here too, so its own page is not read.
 */
@Singleton
public class EtoAdapter implements SourceAdapter {

    static final String ID = "eto";
    private static final String SEARCH = "https://eto.um.warszawa.pl/category/169/announcement";
    private static final Pattern ANNOUNCEMENT_ID = Pattern.compile("/announcement/(\\d+)");
    private static final Pattern PUBLICATION = Pattern.compile("Od\\s+(\\d{2}-\\d{2}-\\d{4})(?:\\s+Do\\s+(\\d{2}-\\d{2}-\\d{4}))?");
    private static final List<String> DISTRICTS = List.of("mokotow", "ursynow");
    private static final List<String> IRRELEVANT = List.of("garaz", "postoj", "komorek", "komorki", "boks", "dotychczas",
            "rozstrzygnieci", "zamknieci", "uniewaznieni", "wyniki");

    private final SearchZone zone;

    public EtoAdapter(SearchZone zone) {
        this.zone = zone;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String label() {
        return "Miasto (ETO)";
    }

    @Override
    public List<SearchScope> scopes() {
        return List.of(SearchScope.WARSAW);
    }

    @Override
    public List<Listing> search(Fetcher fetcher, SearchScope scope) {
        return searchPage(Pages.document(Pages.search(fetcher, SEARCH)));
    }

    List<Listing> searchPage(Document document) {
        if (document.getElementById("listContainer") == null) {
            throw new ParseException("eto: no #listContainer on the list page");
        }
        List<Listing> listings = new ArrayList<>();
        for (Element link : document.select("#listContainer a.announcement-link")) {
            Element box = link.selectFirst("[data-title]");
            if (box == null) {
                continue;
            }
            String title = box.attr("data-title").strip();
            String normalized = Texts.normalize(title);
            if (!relevant(normalized)) {
                continue;
            }
            String url = link.attr("abs:href");
            Matcher id = ANNOUNCEMENT_ID.matcher(url);
            Matcher publication = PUBLICATION.matcher(link.text());
            boolean dated = publication.find();
            listings.add(Listing.builder()
                    .source(ID)
                    .externalId(id.find() ? id.group(1) : box.attr("data-id"))
                    .url(url)
                    .title(title)
                    .address("Warszawa")
                    .images(List.of())
                    .postedAt(dated ? Pages.localDate(publication.group(1)).orElse(null) : null)
                    .expiresAt(dated && publication.group(2) != null ? endOfDay(publication.group(2)) : null)
                    .kind(OfferKind.NOTICE)
                    // Tenders of other ZGN offices link to their own systems; the title is all there is
                    .complete(!url.contains("eto.um.warszawa.pl"))
                    .active(true)
                    .build());
        }
        return listings;
    }

    private boolean relevant(String normalizedTitle) {
        boolean inZone = DISTRICTS.stream().anyMatch(normalizedTitle::contains) || zone.keywordMatches(normalizedTitle, true).isPresent();
        return inZone && IRRELEVANT.stream().noneMatch(normalizedTitle::contains);
    }

    private static Instant endOfDay(String date) {
        return Pages.localDate(date).map(start -> start.plusSeconds(24 * 60 * 60 - 1)).orElse(null);
    }

    @Override
    public DetailResult detail(Fetcher fetcher, Listing listing) {
        Page page = fetcher.get(listing.url());
        Optional<DetailResult.Gone> gone = Pages.goneOrNull(page, "/announcement/");
        if (gone.isPresent()) {
            return gone.get();
        }
        Document document = Pages.document(page);
        Element content = Optional.ofNullable(document.selectFirst(".announcement-content, .content-announcement, article"))
                .orElse(document.selectFirst("main"));
        // Readability finds the notice's text on most pages; the selectors are the fallback for the ones it cannot read
        String text = Texts.pageToMarkdown(page.finalUrl(), page.body())
                .orElseGet(() -> content == null ? "" : Texts.htmlToMarkdown(content.html()));
        return Pages.found(page, listing.toBuilder().description(text).complete(true).build());
    }
}
