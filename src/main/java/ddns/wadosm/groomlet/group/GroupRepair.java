package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.offer.OfferStore;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.SearchScope;
import ddns.wadosm.groomlet.zone.Placement;
import ddns.wadosm.groomlet.zone.ZoneClassifier;
import io.micronaut.context.event.StartupEvent;
import io.micronaut.runtime.event.annotation.EventListener;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * On startup: applies the current zone rules and location labels to every stored offer (so a changed rule takes effect without a crawl)
 * and heals the groups.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
class GroupRepair {

    private final OfferStore offers;
    private final ZoneClassifier zone;
    private final GroupService groups;

    @EventListener
    void onStartup(StartupEvent event) {
        long changed = offers.all().stream().filter(offer -> offer.areaInRange()).filter(offer -> {
            Listing listing = withLegacyScope(offer.listing());
            Placement match = zone.evaluate(listing);
            if (match.inZone() == offer.inZone() && match.reason().equals(offer.zoneReason()) && match.core() == offer.core()
                    && match.location().equals(offer.location()) && listing.equals(offer.listing())) {
                return false;
            }
            offers.save(offer.toBuilder().listing(listing).inZone(match.inZone()).zoneReason(match.reason()).core(match.core()).location(match.location()).build());
            return true;
        }).count();
        if (changed > 0) {
            log.info("Zone changed for {} offers", changed);
        }
        groups.repair();
    }

    /**
     * Offers stored before the Ursynów and whole-Warsaw searches existed were all found by the Mokotów search.
     */
    private static Listing withLegacyScope(Listing listing) {
        return listing.scope() == null && listing.kindOrDefault() != OfferKind.NOTICE ? listing.withScope(SearchScope.MOKOTOW) : listing;
    }
}
