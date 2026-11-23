package ddns.wadosm.groomlet.zone;

import ddns.wadosm.groomlet.location.Gazetteer;
import ddns.wadosm.groomlet.location.Location;
import ddns.wadosm.groomlet.location.Locator;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;

import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The search range: Mokotów and Ursynów, Służew/Ksawerów preferred.
 * <ul>
 *     <li>Służew/Ksawerów by the rules of {@link SearchZone} (outlines, its streets and metro stations);</li>
 *     <li>otherwise the offer's {@link Location}: a precise pin in the two districts or at most
 *     {@link SearchZone#MARGIN_METERS} outside them; else the districts its title, address or description names
 *     (see {@link Locator}); else the district search of the portal that found it.</li>
 * </ul>
 * An offer found only by a portal's whole-Warsaw search that says nothing of where it is stays out.
 */
@Singleton
@RequiredArgsConstructor
public class ZoneClassifier {

    private final SearchZone core;
    private final Locator locator;
    private final Gazetteer gazetteer;

    public Placement evaluate(Listing listing) {
        Location location = locator.locate(listing);
        ZoneMatch coreMatch = core.evaluate(listing);
        if (listing.kindOrDefault() == OfferKind.NOTICE) {
            return new Placement(true, coreMatch.reason(), false, location);
        }
        if (coreMatch.inZone()) {
            return new Placement(true, coreMatch.reason(), true, location);
        }
        if (location.basis() == Location.Basis.POSITION) {
            return byPosition(listing.geo(), location);
        }
        if (location.within(locator.targets())) {
            return new Placement(true, location.reason(), false, location);
        }
        if (location.known()) {
            return new Placement(false, "%s (%s)".formatted(String.join("/", location.districts()), location.reason()), false, location);
        }
        return new Placement(false, "nie wiadomo gdzie (wyszukiwanie w całej Warszawie)", false, location);
    }

    private Placement byPosition(Geo geo, Location location) {
        String place = Optional.ofNullable(location.quarter()).map(quarter -> location.district() + " › " + quarter).orElse(location.district());
        if (locator.targets().contains(location.district())) {
            return new Placement(true, "pozycja: " + place, false, location);
        }
        Optional<String> nearTarget = locator.targets().stream()
                .filter(district -> gazetteer.metersOutside(district, geo) <= SearchZone.MARGIN_METERS).findFirst();
        return nearTarget.map(district -> new Placement(true, "pozycja: %s, przy granicy %s".formatted(place, district), false, location))
                .orElseGet(() -> new Placement(false, "pozycja: " + place, false, location));
    }

    /**
     * True when the search result alone places the offer outside the range, so its page need not be read: a district
     * other than Mokotów and Ursynów in its title or address, or its pin.
     */
    public boolean clearlyElsewhere(Listing listing) {
        Placement placement = evaluate(listing);
        return !placement.inZone() && placement.location().known();
    }

    public String describe() {
        return core.describe() + " (preferowane), " + locator.targets().stream().collect(Collectors.joining(", "));
    }
}
