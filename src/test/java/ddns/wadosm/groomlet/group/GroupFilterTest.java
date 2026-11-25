package ddns.wadosm.groomlet.group;

import ddns.wadosm.groomlet.enrich.OfferFacts;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GroupFilterTest {

    private static OfferFacts facts(OfferFacts.Floor floor, Boolean water, OfferFacts.Heat heating, List<OfferFacts.Flooring> flooring,
                                    OfferFacts.Use use) {
        return new OfferFacts(floor, use, null, null, null, water, null, null, null, null, null, null, null, heating, null, flooring,
                null, null, null, null);
    }

    private static GroupFilter filter(Map<Facet, Set<String>> include, Map<Facet, Set<String>> exclude) {
        return new GroupFilter(GroupFilter.View.ACTIVE, null, null, null, null, null, GroupFilter.Sort.NEWEST, include, exclude, false);
    }

    @Test
    void adSilentAboutAFacetAlwaysPasses() {
        OfferFacts silent = facts(null, null, null, List.of(), null);
        GroupFilter strict = filter(Map.of(Facet.WATER, Set.of("yes"), Facet.HEATING, Set.of("central")),
                Map.of(Facet.HEATING, Set.of("electric"), Facet.FLOOR, Set.of("above1")));

        assertThat(strict.matches(silent)).isTrue();
        assertThat(strict.matches(null)).isTrue();
    }

    @Test
    void unknownRuledOutDropsTheSilentAds() {
        GroupFilter statedWater = filter(Map.of(), Map.of(Facet.WATER, Set.of(GroupFilter.UNKNOWN, "no")));

        assertThat(statedWater.matches(facts(null, null, null, List.of(), null))).isFalse();
        assertThat(statedWater.matches(facts(null, false, null, List.of(), null))).isFalse();
        assertThat(statedWater.matches(facts(null, true, null, List.of(), null))).isTrue();
    }

    @Test
    void ruledOutValueDrops() {
        GroupFilter noElectric = filter(Map.of(), Map.of(Facet.HEATING, Set.of("electric")));

        assertThat(noElectric.matches(facts(null, null, OfferFacts.Heat.ELECTRIC, List.of(), null))).isFalse();
        assertThat(noElectric.matches(facts(null, null, OfferFacts.Heat.CENTRAL, List.of(), null))).isTrue();
    }

    @Test
    void wantedValuesKeepOnlyThoseThatStateOne() {
        GroupFilter lowFloors = filter(Map.of(Facet.FLOOR, Set.of("basement", "ground")), Map.of());

        assertThat(lowFloors.matches(facts(OfferFacts.Floor.HIGH_GROUND, null, null, List.of(), null))).isTrue();
        assertThat(lowFloors.matches(facts(OfferFacts.Floor.SEVERAL, null, null, List.of(), null))).isTrue();
        assertThat(lowFloors.matches(facts(OfferFacts.Floor.FIRST, null, null, List.of(), null))).isFalse();
        assertThat(lowFloors.matches(facts(OfferFacts.Floor.THIRD, null, null, List.of(), null))).isFalse();
    }

    @Test
    void floorCoveringsAreASet() {
        List<OfferFacts.Flooring> tilesAndCarpet = List.of(OfferFacts.Flooring.TILES, OfferFacts.Flooring.CARPET);

        assertThat(filter(Map.of(Facet.FLOORING, Set.of("tiles")), Map.of()).matches(facts(null, null, null, tilesAndCarpet, null))).isTrue();
        assertThat(filter(Map.of(), Map.of(Facet.FLOORING, Set.of("carpet"))).matches(facts(null, null, null, tilesAndCarpet, null))).isFalse();
    }

    @Test
    void officeRuledOutByHand() {
        GroupFilter noOffice = filter(Map.of(), Map.of(Facet.USE, Set.of("office")));

        assertThat(noOffice.matches(facts(null, null, null, List.of(), OfferFacts.Use.OFFICE))).isFalse();
        assertThat(noOffice.matches(facts(null, null, null, List.of(), OfferFacts.Use.BEAUTY))).isTrue();
    }

    @Test
    void restListsExactlyWhatTheFiltersDrop() {
        Map<Facet, Set<String>> noOffice = Map.of(Facet.USE, Set.of("office"));
        GroupFilter rest = new GroupFilter(GroupFilter.View.ACTIVE, null, null, null, null, null, GroupFilter.Sort.NEWEST, Map.of(), noOffice, true);
        OfferFacts office = facts(null, null, null, List.of(), OfferFacts.Use.OFFICE);
        OfferFacts salon = facts(null, null, null, List.of(), OfferFacts.Use.BEAUTY);

        assertThat(rest.lists(office)).isTrue();
        assertThat(rest.lists(salon)).isFalse();
        assertThat(filter(Map.of(), noOffice).lists(salon)).isTrue();
    }

    @Test
    void toiletAndVentilationFilterLikeWater() {
        OfferFacts withToiletNoVentilation = new OfferFacts(null, null, null, null, null, null, null, true, false, null, null, null,
                null, null, null, null, null, null, null, null);

        assertThat(filter(Map.of(Facet.TOILET, Set.of("yes")), Map.of()).matches(withToiletNoVentilation)).isTrue();
        assertThat(filter(Map.of(), Map.of(Facet.VENTILATION, Set.of("no"))).matches(withToiletNoVentilation)).isFalse();
        assertThat(filter(Map.of(), Map.of(Facet.TOILET, Set.of("no"))).matches(facts(null, null, null, null, null))).isTrue();
    }

    @Test
    void facetsHaveCamelCaseApiNames() {
        assertThat(Facet.HOT_WATER.apiName()).isEqualTo("hotWater");
        assertThat(Facet.byApiName("airConditioning")).contains(Facet.AIR_CONDITIONING);
        assertThat(Facet.byApiName("nope")).isEmpty();
    }
}
