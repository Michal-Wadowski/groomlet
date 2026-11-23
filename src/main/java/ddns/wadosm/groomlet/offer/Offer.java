package ddns.wadosm.groomlet.offer;

import ddns.wadosm.groomlet.location.Location;
import ddns.wadosm.groomlet.source.Listing;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import lombok.Builder;
import lombok.With;

import java.time.Instant;
import java.util.List;

/**
 * One offer of one portal as stored, with what the crawl learned about it.
 *
 * @param areaInRange false when the floor area is outside the configured range: kept only so its page is not read
 *                    again on every run, never shown
 * @param missedRuns  consecutive runs in which the portal's search did not list it
 * @param imageHashes fingerprints of the first photos (see {@code image.ImageFingerprints}), used to find duplicates
 * @param inZone      in the search range (Mokotów, Ursynów), see {@code zone.ZoneClassifier}
 * @param core        in Służew/Ksawerów, the preferred part of the range
 * @param location    district, quarter and street as far as known
 * @param groupId     the place it belongs to, together with the same offer on other portals
 */
@Serdeable
@Builder(toBuilder = true)
@With
public record Offer(String id,
                    Listing listing,
                    Instant firstSeenAt,
                    Instant lastSeenAt,
                    boolean active,
                    @Nullable String inactiveReason,
                    @Nullable Instant inactiveAt,
                    int missedRuns,
                    boolean areaInRange,
                    boolean inZone,
                    @Nullable String zoneReason,
                    boolean core,
                    @Nullable Location location,
                    @Nullable List<Long> imageHashes,
                    @Nullable String groupId) {

    public List<Long> hashes() {
        return imageHashes == null ? List.of() : imageHashes;
    }

    public String source() {
        return listing.source();
    }

    public Offer deactivated(String reason, Instant at) {
        return active ? toBuilder().active(false).inactiveReason(reason).inactiveAt(at).build() : this;
    }

    /**
     * The date used for "newest first": the portal's publication date, else when the crawl first saw it.
     */
    public Instant publishedAt() {
        return listing.postedAt() != null ? listing.postedAt() : firstSeenAt;
    }
}
