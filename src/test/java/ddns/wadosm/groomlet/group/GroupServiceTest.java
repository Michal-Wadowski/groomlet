package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.offer.InMemoryStores;
import ddns.wadosm.groomlet.offer.Offer;
import ddns.wadosm.groomlet.offer.OfferGroup;
import ddns.wadosm.groomlet.source.Listing;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroupServiceTest {

    private static final String TEXT = "Do wynajęcia lokal usługowy na parterze nowego budynku przy ulicy Wałbrzyskiej, duża witryna, "
            + "osobne wejście z ulicy, zaplecze socjalne z łazienką, klimatyzacja, idealny na salon kosmetyczny lub gabinet.";

    private final InMemoryStores.Offers offers = new InMemoryStores.Offers();
    private final InMemoryStores.Groups groups = new InMemoryStores.Groups();
    private final GroupService service = new GroupService(offers, groups, Clock.fixed(Instant.parse("2026-11-15T10:00:00Z"), ZoneOffset.UTC));

    private Offer offer(String source, String id, double area, String description) {
        Listing listing = Listing.builder().source(source).externalId(id).url("u").area(area).price(4000.0).address("x")
                .description(description).active(true).build();
        Offer offer = Offer.builder().id(listing.id()).listing(listing).firstSeenAt(Instant.EPOCH).lastSeenAt(Instant.EPOCH)
                .active(true).areaInRange(true).inZone(true).build();
        offers.save(offer);
        return offer;
    }

    @Test
    void sameOfferOnTwoPortalsIsOneGroupAndKeepsTheDecision() {
        Offer first = service.assign(offer("gratka", "1", 40, TEXT));
        service.dismiss(first.groupId(), true);

        Offer second = service.assign(offer("olx", "2", 40, TEXT));

        assertThat(second.groupId()).isEqualTo(first.groupId());
        assertThat(groups.all()).singleElement().satisfies(group -> {
            assertThat(group.offerIds()).containsExactly("gratka:1", "olx:2");
            assertThat(group.dismissed()).isTrue();
        });
    }

    @Test
    void differentOffersGetTheirOwnGroups() {
        Offer first = service.assign(offer("gratka", "1", 40, TEXT));
        Offer second = service.assign(offer("olx", "2", 55, "Zupełnie inny lokal"));

        assertThat(second.groupId()).isNotEqualTo(first.groupId());
    }

    @Test
    void splitAndMerge() {
        Offer first = service.assign(offer("gratka", "1", 40, TEXT));
        service.assign(offer("olx", "2", 40, TEXT));
        service.favorite(first.groupId(), true);

        OfferGroup separate = service.split(first.groupId(), "olx:2").orElseThrow();

        assertThat(offers.find("olx:2").orElseThrow().groupId()).isEqualTo(separate.id());
        assertThat(groups.find(first.groupId()).orElseThrow().offerIds()).containsExactly("gratka:1");

        OfferGroup merged = service.merge(separate.id(), first.groupId()).orElseThrow();

        assertThat(groups.all()).singleElement().isEqualTo(merged);
        assertThat(merged.favorite()).isTrue();
        assertThat(merged.offerIds()).containsExactlyInAnyOrder("gratka:1", "olx:2");
    }

    @Test
    void removingTheLastOfferKeepsOnlyDecidedGroups() {
        Offer kept = service.assign(offer("gratka", "1", 40, TEXT));
        service.favorite(kept.groupId(), true);
        Offer dropped = service.assign(offer("olx", "2", 55, "Inny"));

        service.removeOffers(List.of(offers.find("gratka:1").orElseThrow(), offers.find("olx:2").orElseThrow()));

        assertThat(groups.all()).extracting(OfferGroup::id).containsExactly(kept.groupId()).doesNotContain(dropped.groupId());
    }

    @Test
    void assigningTwiceKeepsTheGroup() {
        Offer first = service.assign(offer("olx", "1", 40, TEXT));

        Offer again = service.assign(first.withGroupId(null));

        assertThat(again.groupId()).isEqualTo(first.groupId());
        assertThat(groups.all()).hasSize(1);
    }

    @Test
    void repairKeepsEachOfferInTheGroupItPointsTo() {
        Offer offer = service.assign(offer("olx", "1", 40, TEXT));
        groups.save(OfferGroup.builder().id("stale").offerIds(List.of(offer.id())).createdAt(Instant.EPOCH).build());

        service.repair();

        assertThat(groups.all()).extracting(OfferGroup::id).containsExactly(offer.groupId());
    }

    @Test
    void regroupKeepsDecisions() {
        Offer first = service.assign(offer("gratka", "1", 40, TEXT));
        service.assign(offer("olx", "2", 40, TEXT));
        service.dismiss(first.groupId(), true);

        int count = service.regroup();

        assertThat(count).isEqualTo(1);
        assertThat(groups.all()).singleElement().satisfies(group -> {
            assertThat(group.id()).isNotEqualTo(first.groupId());
            assertThat(group.dismissed()).isTrue();
            assertThat(group.offerIds()).containsExactlyInAnyOrder("gratka:1", "olx:2");
        });
    }
}
