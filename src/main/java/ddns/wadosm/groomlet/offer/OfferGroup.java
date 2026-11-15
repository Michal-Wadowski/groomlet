package ddns.wadosm.groomlet.offer;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import lombok.Builder;
import lombok.With;

import java.time.Instant;
import java.util.List;

/**
 * One place for rent: the offers of all portals that show it, and what the user decided about it. Decisions belong to
 * the place, so a re-published offer that joins a dismissed group stays dismissed.
 */
@Serdeable
@Builder(toBuilder = true)
@With
public record OfferGroup(String id,
                         List<String> offerIds,
                         Instant createdAt,
                         boolean favorite,
                         @Nullable Instant favoriteAt,
                         boolean dismissed,
                         @Nullable Instant dismissedAt) {

    public boolean keep() {
        return favorite || dismissed;
    }
}
