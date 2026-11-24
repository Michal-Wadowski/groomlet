package ddns.wadosm.groomlet.location;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.Geo;
import ddns.wadosm.groomlet.source.Listing;
import ddns.wadosm.groomlet.source.SearchScope;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LocatorTest {

    private final Locator locator = Fixtures.locator();

    private static Listing listing(String title, String address, String description, Geo geo, SearchScope scope) {
        return Listing.builder().source("test").externalId("1").url("u").title(title).address(address).description(description)
                .geo(geo).scope(scope).active(true).build();
    }

    @Test
    void precisePinGivesTheQuarter() {
        Location location = locator.locate(listing("Lokal", "ul. Wałbrzyska 11", null, new Geo(52.17403707, 21.02079025, true), null));

        assertThat(location.basis()).isEqualTo(Location.Basis.POSITION);
        assertThat(location.district()).isEqualTo("Mokotów");
        assertThat(location.quarter()).isEqualTo("Służew");
        assertThat(location.street()).isEqualTo("Wałbrzyska");
    }

    @Test
    void quarterOrDistrictInTheHeading() {
        assertThat(locator.locate(listing("Lokal na Stegnach", "Warszawa", null, null, SearchScope.WARSAW)))
                .satisfies(location -> {
                    assertThat(location.district()).isEqualTo("Mokotów");
                    assertThat(location.quarter()).isEqualTo("Stegny");
                });
        assertThat(locator.locate(listing("Lokal usługowy", "Warszawa, Ursynów, Kabaty", null, null, SearchScope.WARSAW)).quarter())
                .isEqualTo("Kabaty");
        assertThat(locator.locate(listing("Biuro", "Warszawa, Wola", null, null, SearchScope.WARSAW)).district()).isEqualTo("Wola");
        assertThat(locator.locate(listing("Lokal biurowy 48 m2, Ursynów", "Warszawa, Ursynów", null, null, SearchScope.URSYNOW)).street())
                .isNull();
    }

    @Test
    void districtNameInTheDescriptionIsNotAStreetEndingWithTheSameWord() {
        Location location = locator.locate(listing("Lokal 44m2 Warszawa", "Warszawa",
                "Nowoczesne biuro 44 m² - Praga Północ, ul. Jagiellońska Lokalizacja: ul. Jagiellońska, Praga Północ, Warszawa", null,
                SearchScope.WARSAW));

        assertThat(location.district()).isNotEqualTo("Mokotów");
        assertThat(location.street()).isNotEqualTo("Grupy AK „Północ”");
    }

    @Test
    void streetOnlyWhereItReadsAsAnAddress() {
        assertThat(locator.locate(listing("Lokal przy ul. Wałbrzyskiej", "Warszawa", null, null, SearchScope.WARSAW)))
                .satisfies(location -> {
                    assertThat(location.street()).isEqualTo("Wałbrzyska");
                    assertThat(location.district()).isEqualTo("Mokotów");
                });
        assertThat(locator.locate(listing("Lokal", "Puławska 145, Warszawa", null, null, SearchScope.WARSAW)))
                .satisfies(location -> {
                    assertThat(location.street()).isEqualTo("Puławska");
                    assertThat(location.districts()).contains("Mokotów", "Ursynów");
                    assertThat(location.within(locator.targets())).isTrue();
                });
        assertThat(locator.locate(listing("Lokal użytkowy Warszawa Mokotów, Marynarska", "Warszawa (Mokotów)", null, null,
                SearchScope.MOKOTOW))).satisfies(location -> {
                    assertThat(location.street()).isEqualTo("Marynarska");
                    assertThat(location.quarter()).isEqualTo("Służewiec");
                });
        assertThat(locator.locate(listing("Prosta sprawa, lokal od zaraz", "Warszawa", null, null, SearchScope.WARSAW)).known()).isFalse();
    }

    @Test
    void mokotowskaStreetIsNotMokotow() {
        Location location = locator.locate(listing("Lokal ul. Mokotowska", "Warszawa", null, null, SearchScope.WARSAW));

        assertThat(location.district()).isEqualTo("Śródmieście");
    }

    @Test
    void descriptionPlacesOnlyInTheTargetDistricts() {
        assertThat(locator.locate(listing("Lokal", "Warszawa", "Świetny lokal na Ursynowie, blisko metra.", null, SearchScope.WARSAW)))
                .satisfies(location -> {
                    assertThat(location.district()).isEqualTo("Ursynów");
                    assertThat(location.basis()).isEqualTo(Location.Basis.DESCRIPTION);
                });
        assertThat(locator.locate(listing("Lokal", "Warszawa", "Lokal na Woli, 10 minut od centrum.", null, SearchScope.WARSAW)).known())
                .isFalse();
    }

    @Test
    void headingBeatsTheDescriptionAndThePortalSearch() {
        Location location = locator.locate(listing("Lokal na Woli", "Warszawa", "Blisko Mokotowa.", null, SearchScope.MOKOTOW));

        assertThat(location.district()).isEqualTo("Wola");
    }

    @Test
    void portalDistrictWhenNothingElseIsKnown() {
        Location location = locator.locate(listing("Lokal użytkowy", "Warszawa", "Duży lokal.", null, SearchScope.URSYNOW));

        assertThat(location.district()).isEqualTo("Ursynów");
        assertThat(location.basis()).isEqualTo(Location.Basis.PORTAL);
    }

    @Test
    void commonWordQuartersAreIgnoredInSentences() {
        Location location = locator.locate(listing("Lokal blisko lasu, koło metra", "Warszawa", null, null, SearchScope.WARSAW));

        assertThat(location.known()).isFalse();
    }

    @Test
    void streetFormsIncludeInflectionsAndTheSurname() {
        assertThat(Locator.streetForms("Puławska")).contains(java.util.List.of("pulawskiej"));
        assertThat(Locator.streetForms("aleja Niepodległości")).contains(java.util.List.of("niepodleglosci"));
        assertThat(Locator.streetForms("Józefa Piłsudskiego")).contains(java.util.List.of("pilsudskiego"));
    }
}
