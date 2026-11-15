package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.offer.OfferStore;
import ddns.wadosm.groomlet.zone.SearchZone;
import ddns.wadosm.groomlet.zone.ZoneMatch;
import io.micronaut.context.event.StartupEvent;
import io.micronaut.runtime.event.annotation.EventListener;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * On startup: applies the current zone rules to every stored offer (so a changed rule takes effect without a crawl)
 * and heals the groups.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
class GroupRepair {

    private final OfferStore offers;
    private final SearchZone zone;
    private final GroupService groups;

    @EventListener
    void onStartup(StartupEvent event) {
        long changed = offers.all().stream().filter(offer -> offer.areaInRange()).filter(offer -> {
            ZoneMatch match = zone.evaluate(offer.listing());
            if (match.inZone() == offer.inZone() && match.reason().equals(offer.zoneReason())) {
                return false;
            }
            offers.save(offer.toBuilder().inZone(match.inZone()).zoneReason(match.reason()).build());
            return true;
        }).count();
        if (changed > 0) {
            log.info("Zone changed for {} offers", changed);
        }
        groups.repair();
    }
}
