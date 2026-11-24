package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.enrich.Enrichment;
import ddns.wadosm.groomlet.enrich.EnrichmentStore;
import ddns.wadosm.groomlet.enrich.OfferFacts;
import ddns.wadosm.groomlet.image.DifferenceHash;
import ddns.wadosm.groomlet.location.Location;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.offer.OfferGroup;
import ddns.wadosm.groomlet.parse.Texts;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.OfferKind;
import ddns.wadosm.groomlet.source.SourceAdapter;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.inject.Singleton;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * What the app shows: a group summarised from its offers (the representative offer gives title, price and area; the
 * photos of all offers are pooled), and the full detail with each portal's own description.
 */
@Singleton
public class GroupViews {

    static final int LIST_IMAGES = 6;
    static final int DETAIL_IMAGES = 60;
    static final Duration NEW_FOR = Duration.ofDays(3);
    /** A second price is shown only when the portals differ by more than this. */
    static final double PRICE_SPREAD = 0.02;
    private static final double ROUND_TO_TENTHS = 10.0;

    private final GroupService groups;
    private final EnrichmentStore enrichments;
    private final Map<String, String> labels;
    private final Clock clock;

    public GroupViews(GroupService groups, EnrichmentStore enrichments, List<SourceAdapter> adapters, Clock clock) {
        this.groups = groups;
        this.enrichments = enrichments;
        this.labels = adapters.stream().collect(Collectors.toMap(SourceAdapter::id, SourceAdapter::label));
        this.clock = clock;
    }

    @Serdeable
    public record SourceLink(String offerId, String source, String label, String url, boolean active, @Nullable Double price) {
    }

    @Serdeable
    public record Summary(String id,
                          @Nullable String title,
                          @Nullable Double price,
                          @Nullable Double priceMax,
                          @Nullable Double area,
                          @Nullable Double pricePerM2,
                          @Nullable String address,
                          List<String> images,
                          List<String> spareImages,
                          int imageCount,
                          List<SourceLink> sources,
                          Instant publishedAt,
                          Instant firstSeenAt,
                          boolean isNew,
                          boolean favorite,
                          boolean dismissed,
                          boolean active,
                          boolean inZone,
                          @Nullable String zoneReason,
                          OfferKind kind,
                          @Nullable Instant expiresAt,
                          boolean core,
                          @Nullable Location location,
                          @Nullable OfferFacts facts,
                          boolean factsPending) {
    }

    @Serdeable
    public record OfferView(String id,
                            String source,
                            String label,
                            String url,
                            @Nullable String title,
                            @Nullable Double price,
                            @Nullable Double area,
                            @Nullable String address,
                            @Nullable String description,
                            List<String> images,
                            @Nullable Map<String, String> attributes,
                            @Nullable Geo geo,
                            @Nullable Instant postedAt,
                            Instant firstSeenAt,
                            Instant lastSeenAt,
                            boolean active,
                            @Nullable String inactiveReason,
                            @Nullable String zoneReason,
                            @Nullable Location location,
                            @Nullable OfferFacts facts,
                            @Nullable String factsError) {
    }

    @Serdeable
    public record Detail(Summary summary, List<String> images, List<String> spareImages, List<OfferView> offers, @Nullable Geo geo) {
    }

    public List<Summary> list(GroupFilter filter) {
        GroupService.Snapshot snapshot = groups.snapshot();
        Map<String, Enrichment> read = enrichmentsByOffer();
        List<String> words = Arrays.stream(Texts.normalize(filter.query()).split(" ")).filter(word -> !word.isEmpty()).toList();
        return snapshot.groups().stream()
                .map(group -> new Entry(group, snapshot.members(group)))
                .filter(entry -> !entry.members().isEmpty())
                .filter(entry -> matchesView(entry, filter.view()))
                .filter(entry -> filter.source() == null || entry.members().stream().anyMatch(offer -> offer.source().equals(filter.source())))
                .filter(entry -> words.isEmpty() || matchesWords(entry.members(), words))
                .map(entry -> summary(entry.group(), entry.members(), read))
                .filter(summary -> within(summary.area(), filter.areaMin(), filter.areaMax()))
                .filter(summary -> within(summary.price(), filter.priceMin(), filter.priceMax()))
                .filter(summary -> matchesPlace(summary, filter))
                .filter(summary -> matchesFacts(summary.facts(), filter))
                .sorted(comparator(filter.sort()))
                .toList();
    }

    public Optional<Detail> detail(String groupId) {
        GroupService.Snapshot snapshot = groups.snapshot();
        Map<String, Enrichment> read = enrichmentsByOffer();
        return snapshot.groups().stream().filter(group -> group.id().equals(groupId)).findFirst().map(group -> {
            List<Offer> members = ordered(snapshot.members(group));
            Geo geo = members.stream().map(offer -> offer.listing().geo()).filter(Objects::nonNull)
                    .max(Comparator.comparing(Geo::precise)).orElse(null);
            Photos photos = pooledImages(members, DETAIL_IMAGES);
            return new Detail(summary(group, members, read), photos.shown(), photos.spare(),
                    members.stream().map(offer -> offerView(offer, read.get(offer.id()))).toList(), geo);
        });
    }

    private static boolean matchesView(Entry entry, GroupFilter.View view) {
        boolean active = entry.members().stream().anyMatch(Offer::active);
        boolean inZone = entry.members().stream().anyMatch(Offer::inZone);
        OfferGroup group = entry.group();
        return switch (view) {
            case ACTIVE -> active && inZone && !group.dismissed();
            case FAVORITES -> group.favorite();
            case DISMISSED -> group.dismissed();
            case OUTSIDE -> active && !inZone && !group.dismissed();
            case ENDED -> !active && !group.dismissed();
        };
    }

    private static boolean matchesPlace(Summary summary, GroupFilter filter) {
        Optional<Location> location = Optional.ofNullable(summary.location());
        return (!filter.coreOnly() || summary.core())
                && (filter.district() == null || location.map(Location::districts).orElse(List.of()).contains(filter.district()))
                && (filter.quarter() == null || location.map(Location::quarter).filter(filter.quarter()::equals).isPresent());
    }

    private static boolean matchesFacts(@Nullable OfferFacts facts, GroupFilter filter) {
        if (filter.maxFloor() == null && filter.use() == null && filter.features().isEmpty()) {
            return true;
        }
        return facts != null
                && (filter.maxFloor() == null || facts.floor() != null && facts.floor().level() <= filter.maxFloor())
                && (filter.use() == null || filter.use() == facts.use())
                && filter.features().stream().allMatch(feature -> feature.presentIn(facts));
    }

    private static boolean matchesWords(List<Offer> members, List<String> words) {
        String text = members.stream().map(Offer::listing)
                .map(listing -> listing.title() + " " + listing.address() + " " + listing.description())
                .map(Texts::normalize).collect(Collectors.joining(" "));
        return words.stream().allMatch(text::contains);
    }

    private static boolean within(Double value, Double min, Double max) {
        if (value == null) {
            return min == null && max == null;
        }
        return (min == null || value >= min) && (max == null || value <= max);
    }

    private static Comparator<Summary> comparator(GroupFilter.Sort sort) {
        Comparator<Summary> newest = Comparator.comparing(Summary::publishedAt).reversed();
        return switch (sort) {
            case NEWEST -> newest;
            case PRICE -> Comparator.comparing(Summary::price, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(newest);
            case AREA -> Comparator.comparing(Summary::area, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(newest);
            case PRICE_PER_M2 -> Comparator.comparing(Summary::pricePerM2, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(newest);
        };
    }

    Summary summary(OfferGroup group, List<Offer> members, Map<String, Enrichment> read) {
        List<Offer> ordered = ordered(members);
        Offer representative = ordered.getFirst();
        Listing listing = representative.listing();
        List<Double> prices = ordered.stream().filter(Offer::active).map(offer -> offer.listing().price()).filter(Objects::nonNull).toList();
        Double price = listing.price() != null ? listing.price() : prices.stream().findFirst().orElse(null);
        Double priceMax = prices.stream().max(Double::compare).filter(max -> price != null && max > price * (1 + PRICE_SPREAD)).orElse(null);
        Double area = ordered.stream().map(offer -> offer.listing().area()).filter(Objects::nonNull).findFirst().orElse(null);
        Instant firstSeen = members.stream().map(Offer::firstSeenAt).min(Comparator.naturalOrder()).orElseThrow();
        Photos photos = pooledImages(ordered, DETAIL_IMAGES);
        List<String> pooled = photos.shown();
        return new Summary(
                group.id(),
                listing.title(),
                price,
                priceMax,
                area,
                price != null && area != null && area > 0 ? Math.round(price / area * ROUND_TO_TENTHS) / ROUND_TO_TENTHS : null,
                ordered.stream().map(offer -> offer.listing().address()).filter(address -> !Texts.isBlank(address))
                        .max(Comparator.comparingInt(String::length)).orElse(null),
                pooled.stream().limit(LIST_IMAGES).toList(),
                photos.spare().stream().limit(LIST_IMAGES).toList(),
                pooled.size(),
                ordered.stream().map(offer -> new SourceLink(offer.id(), offer.source(), labels.getOrDefault(offer.source(), offer.source()),
                        offer.listing().url(), offer.active(), offer.listing().price())).toList(),
                members.stream().map(Offer::publishedAt).min(Comparator.naturalOrder()).orElse(firstSeen),
                firstSeen,
                firstSeen.isAfter(clock.instant().minus(NEW_FOR)),
                group.favorite(),
                group.dismissed(),
                members.stream().anyMatch(Offer::active),
                members.stream().anyMatch(Offer::inZone),
                ordered.stream().filter(Offer::inZone).map(Offer::zoneReason).findFirst().orElse(representative.zoneReason()),
                listing.kindOrDefault(),
                listing.expiresAt(),
                members.stream().anyMatch(Offer::core),
                bestLocation(ordered),
                OfferFacts.merge(ordered.stream().map(offer -> read.get(offer.id())).filter(Objects::nonNull).filter(Enrichment::done)
                        .map(Enrichment::facts).filter(Objects::nonNull).toList()).orElse(null),
                ordered.stream().filter(offer -> offer.active() && offer.inZone())
                        .anyMatch(offer -> !Optional.ofNullable(read.get(offer.id())).map(Enrichment::done).orElse(false)));
    }

    /**
     * The most precise location among the offers in the range: a pin before a street in the heading, before the
     * description, before the portal's district search.
     */
    private static Location bestLocation(List<Offer> ordered) {
        return ordered.stream().filter(offer -> offer.location() != null)
                .min(Comparator.comparing((Offer offer) -> !offer.inZone()).thenComparing(offer -> offer.location().basis())
                        .thenComparing(offer -> offer.location().quarter() == null))
                .map(Offer::location).orElse(null);
    }

    private Map<String, Enrichment> enrichmentsByOffer() {
        return enrichments.all().stream().collect(Collectors.toMap(Enrichment::offerId, Function.identity()));
    }

    /**
     * Active before ended, then the richest offer (complete, most photos, longest description) first.
     */
    private static List<Offer> ordered(List<Offer> members) {
        return members.stream().sorted(Comparator.comparing(Offer::active).reversed()
                        .thenComparing((Offer offer) -> offer.listing().complete(), Comparator.reverseOrder())
                        .thenComparing((Offer offer) -> offer.listing().imageList().size(), Comparator.reverseOrder())
                        .thenComparing((Offer offer) -> Optional.ofNullable(offer.listing().description()).map(String::length).orElse(0),
                                Comparator.reverseOrder()))
                .toList();
    }

    /**
     * @param shown photos to show
     * @param spare the same photos from other portals, shown in place of shown ones that no longer load (a portal
     *              deletes photos of an ended offer, Morizon's thumbnail proxy fails)
     */
    private record Photos(List<String> shown, List<String> spare) {
    }

    /**
     * Photos of the richest offer, then of the other offers whose photos are different ones: the same agent's photos
     * re-hosted by another portal (matching fingerprints, or no fingerprints at all) are not repeated, only kept spare.
     */
    private static Photos pooledImages(List<Offer> ordered, int limit) {
        Set<String> images = new LinkedHashSet<>();
        Set<String> spare = new LinkedHashSet<>();
        List<Long> shown = new ArrayList<>();
        for (Offer offer : ordered) {
            boolean repeats = !images.isEmpty() && (offer.hashes().isEmpty() || offer.hashes().stream()
                    .anyMatch(hash -> shown.stream().anyMatch(other -> DifferenceHash.distance(hash, other) <= OfferSimilarity.SAME_PHOTO_BITS)));
            if (repeats) {
                spare.addAll(offer.listing().imageList());
            } else {
                images.addAll(offer.listing().imageList());
                shown.addAll(offer.hashes());
            }
        }
        spare.removeAll(images);
        return new Photos(images.stream().limit(limit).toList(), spare.stream().limit(limit).toList());
    }

    private OfferView offerView(Offer offer, @Nullable Enrichment enrichment) {
        Listing listing = offer.listing();
        return new OfferView(offer.id(), offer.source(), labels.getOrDefault(offer.source(), offer.source()), listing.url(), listing.title(),
                listing.price(), listing.area(), listing.address(), listing.description(), listing.imageList(), listing.attributes(),
                listing.geo(), listing.postedAt(), offer.firstSeenAt(), offer.lastSeenAt(), offer.active(), offer.inactiveReason(),
                offer.zoneReason(), offer.location(), enrichment == null ? null : enrichment.facts(),
                enrichment == null || enrichment.done() ? null : enrichment.error());
    }

    private record Entry(OfferGroup group, List<Offer> members) {
    }
}
