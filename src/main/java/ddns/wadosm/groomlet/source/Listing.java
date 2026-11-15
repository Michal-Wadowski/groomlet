package ddns.wadosm.groomlet.source;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import lombok.Builder;
import lombok.With;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One offer as a portal shows it: from a search result page, or completed from the offer's own page.
 *
 * @param complete    true when it carries everything the app needs (description, photos, location), so the offer
 *                    page does not have to be read
 * @param active      false when the portal itself marks it as ended or archived
 * @param expiresAt   the end of publication, when the portal states it (city notices)
 * @param description plain text, paragraphs separated by blank lines
 */
@Serdeable
@Builder(toBuilder = true)
@With
public record Listing(String source,
                      String externalId,
                      String url,
                      @Nullable String title,
                      @Nullable Double price,
                      @Nullable Double area,
                      @Nullable String address,
                      @Nullable Geo geo,
                      @Nullable List<String> images,
                      @Nullable String description,
                      @Nullable Instant postedAt,
                      @Nullable Instant expiresAt,
                      @Nullable OfferKind kind,
                      boolean complete,
                      boolean active,
                      @Nullable Map<String, String> attributes) {

    public String id() {
        return source + ":" + externalId;
    }

    public List<String> imageList() {
        return images == null ? List.of() : images;
    }

    public OfferKind kindOrDefault() {
        return kind == null ? OfferKind.OFFER : kind;
    }
}
