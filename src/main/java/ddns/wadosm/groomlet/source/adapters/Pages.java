package ddns.wadosm.groomlet.source.adapters;

import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.DetailResult;
import ddns.wadosm.groomlet.source.FetchException;
import ddns.wadosm.groomlet.source.Fetcher;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.Page;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Helpers shared by the adapters.
 */
final class Pages {

    static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final DateTimeFormatter POLISH_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private Pages() {
    }

    /**
     * The completed listing, with the main content of the offer page as Markdown for the language model.
     */
    static DetailResult found(Page page, Listing listing) {
        return new DetailResult.Found(listing.withPageText(Texts.pageToMarkdown(page.finalUrl(), page.body()).orElse(null)));
    }

    static Document document(Page page) {
        return Jsoup.parse(page.body(), page.finalUrl());
    }

    /**
     * Reads a search result page; anything but 200 is an error of the whole search.
     */
    static Page search(Fetcher fetcher, String url) {
        return search(fetcher.get(url));
    }

    static Page search(Page page) {
        if (!page.ok()) {
            throw new FetchException("HTTP " + page.status() + " for " + page.finalUrl());
        }
        return page;
    }

    /**
     * Reads an offer page: 404/410 means the offer is gone, a redirect to a different kind of page (search results,
     * home page) too; null means the page is there.
     */
    static Optional<DetailResult.Gone> goneOrNull(Page page, String expectedPathFragment) {
        if (page.gone()) {
            return Optional.of(new DetailResult.Gone("HTTP " + page.status()));
        }
        if (!page.ok()) {
            throw new FetchException("HTTP " + page.status() + " for " + page.finalUrl());
        }
        if (!page.finalUrl().contains(expectedPathFragment)) {
            return Optional.of(new DetailResult.Gone("przekierowanie na " + page.finalUrl()));
        }
        return Optional.empty();
    }

    static Optional<Instant> instant(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(OffsetDateTime.parse(text.strip().replace(' ', 'T')).toInstant());
        } catch (DateTimeParseException e) {
            return localDate(text);
        }
    }

    /**
     * "2026-11-13", "13.11.2026" or "2026-11-15 06:37:36" (local time) to the start of that moment in Warsaw.
     */
    static Optional<Instant> localDate(String text) {
        String value = text.strip();
        try {
            if (value.matches("\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}(:\\d{2})?")) {
                return Optional.of(java.time.LocalDateTime.parse(value.replace(' ', 'T')).atZone(WARSAW).toInstant());
            }
            if (value.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return Optional.of(LocalDate.parse(value).atStartOfDay(WARSAW).toInstant());
            }
            if (value.matches("\\d{2}[.-]\\d{2}[.-]\\d{4}")) {
                return Optional.of(LocalDate.parse(value.replace('-', '.'), POLISH_DATE).atStartOfDay(WARSAW).toInstant());
            }
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    static String absolute(String base, String href) {
        return href.startsWith("http") ? href : base + (href.startsWith("/") ? href : "/" + href);
    }
}
