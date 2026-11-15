package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.offer.GroupStore;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.offer.OfferGroup;
import ddns.wadosm.groomlet.offer.OfferStore;
import jakarta.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Puts offers into groups (one group = one place on all portals) and keeps the user's decisions on them. All changes
 * go through one lock: the crawl adds offers of several portals at the same time.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor
public class GroupService {

    private final OfferStore offers;
    private final GroupStore groups;
    private final Clock clock;

    /**
     * Joins the offer to the group of the most similar stored offer (inactive ones too, so a re-published offer finds
     * its old group and the decision on it), or starts a new group.
     */
    public synchronized Offer assign(Offer offer) {
        Optional<String> assigned = offers.find(offer.id()).map(Offer::groupId).filter(groupId -> groups.find(groupId).isPresent());
        if (assigned.isPresent()) {
            return offer.withGroupId(assigned.get());
        }
        return assign(offer, offers.all());
    }

    private Offer assign(Offer offer, List<Offer> candidates) {
        Optional<Candidate> best = candidates.stream()
                .filter(other -> other.groupId() != null && !other.id().equals(offer.id()))
                .map(other -> new Candidate(other, OfferSimilarity.compare(offer, other)))
                .filter(candidate -> candidate.match().duplicate())
                .max(Comparator.comparingInt(candidate -> candidate.match().score()));
        Optional<OfferGroup> group = best.flatMap(candidate -> groups.find(candidate.offer().groupId()));
        OfferGroup target = group
                .map(existing -> existing.withOfferIds(withOffer(existing.offerIds(), offer.id())))
                .orElseGet(() -> newGroup(offer.id()));
        best.filter(candidate -> group.isPresent()).ifPresent(candidate ->
                log.info("{} joins {} ({}, like {})", offer.id(), target.id(), candidate.match().reason(), candidate.offer().id()));
        groups.save(target);
        Offer grouped = offer.withGroupId(target.id());
        offers.save(grouped);
        return grouped;
    }

    /**
     * Builds all groups again with the current rules, oldest offers first. A new group is favourite (dismissed) when
     * any of its offers was in a favourite (dismissed) group. Manual splits and merges are not kept.
     *
     * @return the number of groups
     */
    public synchronized int regroup() {
        Map<String, OfferGroup> previous = new HashMap<>();
        groups.all().forEach(group -> group.offerIds().forEach(id -> previous.put(id, group)));
        groups.all().forEach(group -> groups.delete(group.id()));
        List<Offer> grouped = new ArrayList<>();
        offers.all().stream()
                .map(offer -> offer.withGroupId(null))
                .peek(offers::save)
                .filter(Offer::areaInRange)
                .sorted(Comparator.comparing(Offer::firstSeenAt).thenComparing(Offer::id))
                .forEach(offer -> grouped.add(assign(offer, grouped)));
        List<OfferGroup> result = groups.all();
        result.forEach(group -> {
            List<OfferGroup> before = group.offerIds().stream().map(previous::get).filter(Objects::nonNull).toList();
            Optional<OfferGroup> favorite = before.stream().filter(OfferGroup::favorite).findFirst();
            Optional<OfferGroup> dismissed = before.stream().filter(OfferGroup::dismissed).findFirst();
            if (favorite.isPresent() || dismissed.isPresent()) {
                groups.save(group.toBuilder()
                        .favorite(favorite.isPresent()).favoriteAt(favorite.map(OfferGroup::favoriteAt).orElse(null))
                        .dismissed(dismissed.isPresent()).dismissedAt(dismissed.map(OfferGroup::dismissedAt).orElse(null))
                        .build());
            }
        });
        log.info("Regrouped {} offers into {} groups", grouped.size(), result.size());
        return result.size();
    }

    public synchronized Optional<OfferGroup> favorite(String groupId, boolean on) {
        return groups.find(groupId).map(group -> {
            OfferGroup changed = group.toBuilder().favorite(on).favoriteAt(on ? clock.instant() : null).build();
            groups.save(changed);
            return changed;
        });
    }

    public synchronized Optional<OfferGroup> dismiss(String groupId, boolean on) {
        return groups.find(groupId).map(group -> {
            OfferGroup changed = group.toBuilder().dismissed(on).dismissedAt(on ? clock.instant() : null).build();
            groups.save(changed);
            return changed;
        });
    }

    /**
     * Takes a wrongly merged offer out into a group of its own. The automatic grouping never moves it back: it only
     * groups offers that have no group yet.
     */
    public synchronized Optional<OfferGroup> split(String groupId, String offerId) {
        Optional<OfferGroup> group = groups.find(groupId).filter(existing -> existing.offerIds().contains(offerId) && existing.offerIds().size() > 1);
        Optional<Offer> offer = offers.find(offerId);
        if (group.isEmpty() || offer.isEmpty()) {
            return Optional.empty();
        }
        groups.save(group.get().withOfferIds(group.get().offerIds().stream().filter(id -> !id.equals(offerId)).toList()));
        OfferGroup separate = newGroup(offerId);
        groups.save(separate);
        offers.save(offer.get().withGroupId(separate.id()));
        return Optional.of(separate);
    }

    /**
     * Moves all offers of the other group into this one; the result is favourite or dismissed if either was.
     */
    public synchronized Optional<OfferGroup> merge(String groupId, String otherGroupId) {
        Optional<OfferGroup> group = groups.find(groupId);
        Optional<OfferGroup> other = groups.find(otherGroupId).filter(found -> !found.id().equals(groupId));
        if (group.isEmpty() || other.isEmpty()) {
            return Optional.empty();
        }
        List<String> ids = new ArrayList<>(group.get().offerIds());
        other.get().offerIds().stream().filter(id -> !ids.contains(id)).forEach(ids::add);
        OfferGroup merged = group.get().toBuilder()
                .offerIds(ids)
                .favorite(group.get().favorite() || other.get().favorite())
                .favoriteAt(Optional.ofNullable(group.get().favoriteAt()).orElse(other.get().favoriteAt()))
                .dismissed(group.get().dismissed() || other.get().dismissed())
                .dismissedAt(Optional.ofNullable(group.get().dismissedAt()).orElse(other.get().dismissedAt()))
                .build();
        groups.save(merged);
        groups.delete(other.get().id());
        other.get().offerIds().forEach(id -> offers.find(id).ifPresent(offer -> offers.save(offer.withGroupId(merged.id()))));
        return Optional.of(merged);
    }

    /**
     * Removes deleted offers from their groups and deletes groups left empty, unless the user decided about them.
     */
    public synchronized void removeOffers(List<Offer> removed) {
        Map<String, List<String>> byGroup = removed.stream().filter(offer -> offer.groupId() != null)
                .collect(Collectors.groupingBy(Offer::groupId, Collectors.mapping(Offer::id, Collectors.toList())));
        offers.delete(removed.stream().map(Offer::id).toList());
        byGroup.forEach((groupId, ids) -> groups.find(groupId).ifPresent(group -> {
            List<String> left = group.offerIds().stream().filter(id -> !ids.contains(id)).toList();
            if (left.isEmpty() && !group.keep()) {
                groups.delete(groupId);
            } else {
                groups.save(group.withOfferIds(left));
            }
        }));
    }

    /**
     * Makes every group list exactly the offers that point to it, and every offer point to an existing group. Run on
     * startup; it heals what an interrupted run or an old bug left behind.
     */
    public synchronized void repair() {
        Map<String, Offer> all = offers.all().stream().collect(Collectors.toMap(Offer::id, Function.identity()));
        Map<String, OfferGroup> existing = groups.all().stream().collect(Collectors.toMap(OfferGroup::id, Function.identity()));
        all.values().stream().filter(offer -> offer.groupId() != null && !existing.containsKey(offer.groupId()))
                .forEach(offer -> offers.save(offer.withGroupId(null)));
        int changed = 0;
        for (OfferGroup group : existing.values()) {
            List<String> members = group.offerIds().stream().distinct()
                    .filter(id -> all.containsKey(id) && group.id().equals(all.get(id).groupId())).toList();
            if (members.isEmpty() && !group.keep()) {
                groups.delete(group.id());
                changed++;
            } else if (!members.equals(group.offerIds())) {
                groups.save(group.withOfferIds(members));
                changed++;
            }
        }
        if (changed > 0) {
            log.info("Repaired {} groups", changed);
        }
    }

    public Snapshot snapshot() {
        return new Snapshot(groups.all(), offers.all().stream().collect(Collectors.toMap(Offer::id, Function.identity())));
    }

    public record Snapshot(List<OfferGroup> groups, Map<String, Offer> offers) {

        public List<Offer> members(OfferGroup group) {
            return group.offerIds().stream().map(offers::get).filter(Objects::nonNull).toList();
        }
    }

    private OfferGroup newGroup(String offerId) {
        Instant now = clock.instant();
        return OfferGroup.builder().id(UUID.randomUUID().toString()).offerIds(List.of(offerId)).createdAt(now).build();
    }

    private static List<String> withOffer(List<String> ids, String id) {
        if (ids.contains(id)) {
            return ids;
        }
        List<String> result = new ArrayList<>(ids);
        result.add(id);
        return result;
    }

    private record Candidate(Offer offer, OfferSimilarity.Match match) {
    }
}
