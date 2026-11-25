package ddns.wadosm.groomlet.enrich;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class KeywordFactsTest {

    private static String value(String text, String field) {
        return Optional.ofNullable(KeywordFacts.inText(text).get(field)).map(KeywordFacts.Found::value).orElse("?");
    }

    @Test
    void sharedToiletsAreNoToiletInTheUnitAndSayNothingAboutTheDrain() {
        String text = "Aneks kuchenny oraz toalety dostępne dla najemców w częściach wspólnych.";

        assertThat(value(text, "toilet")).isEqualTo("nie");
        assertThat(value(text, "sewage")).isEqualTo("?");
        assertThat(value("Standard: duży open space, toaleta poza lokalem.", "toilet")).isEqualTo("nie");
        assertThat(value("W lokalu łazienka z WC.", "toilet")).isEqualTo("tak");
    }

    @Test
    void negationAndPortalNoAreNo() {
        assertThat(value("Brak klimatyzacji.", "ventilation")).isEqualTo("nie");
        assertThat(value("Klimatyzacja: Nie", "ventilation")).isEqualTo("nie");
        assertThat(value("Lokal klimatyzowany.", "ventilation")).isEqualTo("tak");
    }

    @Test
    void entranceFromACorridorIsNoStreetEntrance() {
        assertThat(value("Wejście do lokalu z korytarza.", "streetEntrance")).isEqualTo("nie");
        assertThat(value("Wejście ze wspólnego korytarza i dwóch klatek schodowych.", "streetEntrance")).isEqualTo("nie");
        assertThat(value("Wejście bezpośrednio z ulicy.", "streetEntrance")).isEqualTo("tak");
    }

    @Test
    void statedFloorWinsOverOtherStoreysButNotAListOfOtherUnits() {
        assertThat(value("Dostęp do wspólnego aneksu na parterze. Piętro: 2", "floor")).isEqualTo("2");
        assertThat(value("Rozkład lokalu: piętro 4/5", "floor")).isEqualTo("4+");
        assertThat(value("Biuro na II piętrze. W budynku dostępne są również 1 piętro 45,54 m2, 2 piętro 24,51 m2", "floor")).isEqualTo("2");
    }

    @Test
    void storeysOfTheBuildingOrTheReceptionAreNotTheUnits() {
        assertThat(value("Lokal na 4-tym piętrze budynku biurowego.", "floor")).isEqualTo("4+");
        assertThat(value("Lokal znajduje się na dwunastym piętrze.", "floor")).isEqualTo("4+");
        assertThat(value("Recepcja na parterze. Biuro znajduje się na 3 piętrze 6-piętrowego budynku.", "floor")).isEqualTo("3");
        assertThat(value("Lokal handlowo-usługowy 56 m2, parter5 w budynku z 1990.", "floor")).isEqualTo("parter");
    }

    @Test
    void portalFieldsWinOverTheText() {
        Map<String, KeywordFacts.Found> facts = KeywordFacts.of("Lokal na 3 piętrze w bloku.", Map.of("Piętro", "Parter/4", "Typ budynku", "Biurowiec"));

        assertThat(facts.get("floor").value()).isEqualTo("parter");
        assertThat(facts.get("residential").value()).isEqualTo("nie");
        assertThat(KeywordFacts.floorValue("-1")).contains("suterena");
        assertThat(KeywordFacts.floorValue("10")).contains("4+");
    }

    @Test
    void useIsWhatTheUnitIsOrWasNotASuggestionOrTheNeighbourhood() {
        assertThat(UseAndNotes.use("Lokal użytkowy", "Idealny na salon kosmetyczny lub biuro.", Map.of())).isEmpty();
        assertThat(UseAndNotes.use("Lokal użytkowy", "W okolicy sklepy i restauracje.", Map.of())).isEmpty();
        assertThat(UseAndNotes.use("Lokal użytkowy", "Na sprzedaż prosperujący salon kosmetyczny.", Map.of())).contains(OfferFacts.Use.BEAUTY);
        assertThat(UseAndNotes.use("Biuro 30 m2 na Mokotowie", "", Map.of())).contains(OfferFacts.Use.OFFICE);
        assertThat(UseAndNotes.use("Lokal", "", Map.of("Typ nieruchomości", "Lokale gastronomiczne"))).contains(OfferFacts.Use.GASTRONOMY);
    }

    @Test
    void notesAreTheAdsOwnSentencesOnAnimalsAndNoise() {
        assertThat(UseAndNotes.notes("Lokal 40 m2. Wspólnota nie zgadza się na zwierzęta. Parking pod budynkiem."))
                .contains("Wspólnota nie zgadza się na zwierzęta.");
        assertThat(UseAndNotes.notes("Lokal 40 m2 z witryną.")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Woda: brak; water; nie", "Lokal nie posiada klimatyzacji.; ventilation; nie", "Klimatyzacja niedostępna.; ventilation; nie",
            "Bez prysznica.; water; ?", "Prysznica brak.; water; ?"})
    void negationAfterOrWithAVerb(String text, String field, String expected) {
        assertThat(Optional.ofNullable(KeywordFacts.inText(text).get(field)).map(KeywordFacts.Found::value).orElse("?"))
                .isEqualTo(expected);
    }
}
