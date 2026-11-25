package ddns.wadosm.groomlet.enrich;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GroomingFactsTest {

    private static String value(String text, String fact) {
        return GroomingFacts.of(text).getOrDefault(fact, List.of()).stream().map(KeywordFacts.Found::value).findFirst().orElse("?");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Ogrzewanie miejskie, ciepła woda z sieci; central",
            "Media i wyposażenie: ogrzewanie: CO miejskie; central",
            "Centralne ogrzewanie w cenie; central",
            "Lokal ogrzewany elektrycznie: ogrzewanie elektryczne; electric",
            "Ogrzewanie gazowe, własny piec; gas",
            "Ogrzewanie: inne; other",
            "Koszty obejmują energię elektryczną, c.o., wodę i ścieki; ?",
            "Cena obejmuje koszty ogrzewania i energii elektrycznej; ?"})
    void heatingSource(String text, String expected) {
        assertThat(value(text, GroomingFacts.HEATING)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Ciepła woda: wodociąg miejski; central",
            "Ciepłą wodę zapewnia bojler; electric",
            "Ogrzewanie elektryczne, ciepła woda z elektrycznego podgrzewacza; electric",
            "Ciepła woda z piecyka gazowego; gas",
            "Woda zimna w cenie; ?"})
    void hotWaterSource(String text, String expected) {
        assertThat(value(text, GroomingFacts.HOT_WATER)).isEqualTo(expected);
    }

    @Test
    void floorCoveringsByKindNotWindowsOrCarpetTiles() {
        assertThat(GroomingFacts.of("Na podłodze gres, w biurze wykładzina dywanowa, okna PCV.").get(GroomingFacts.FLOORING))
                .extracting(KeywordFacts.Found::value).containsExactly(GroomingFacts.TILES, GroomingFacts.CARPET);
        assertThat(value("Podłoga pokryta płytkami ceramicznymi", GroomingFacts.FLOORING)).isEqualTo(GroomingFacts.TILES);
        assertThat(value("Wykładzina dywanowa w płytkach", GroomingFacts.FLOORING)).isEqualTo(GroomingFacts.CARPET);
        assertThat(value("Ściany wyłożone glazurą i płytkami", GroomingFacts.FLOORING)).isEqualTo("?");
        assertThat(value("Na podłodze panele, okna PCV", GroomingFacts.FLOORING)).isEqualTo(GroomingFacts.PANELS);
        assertThat(value("Podłoga z wykładziny PCV", GroomingFacts.FLOORING)).isEqualTo(GroomingFacts.VINYL);
        assertThat(value("Parkiet dębowy", GroomingFacts.FLOORING)).isEqualTo(GroomingFacts.WOOD);
    }

    @Test
    void airConditioningSaidYesOrNo() {
        assertThat(value("Lokal klimatyzowany", GroomingFacts.AIR_CONDITIONING)).isEqualTo(KeywordFacts.YES);
        assertThat(value("Brak klimatyzacji", GroomingFacts.AIR_CONDITIONING)).isEqualTo(KeywordFacts.NO);
        assertThat(value("Klimatyzacja: nie, wentylacja: tak", GroomingFacts.AIR_CONDITIONING)).isEqualTo(KeywordFacts.NO);
    }

    @Test
    void showerOfTheUnitNotOfTheBuilding() {
        assertThat(value("W łazience kabina prysznicowa i umywalka", GroomingFacts.BATH_POINT)).isEqualTo(KeywordFacts.YES);
        assertThat(value("Odpływ w podłodze", GroomingFacts.BATH_POINT)).isEqualTo(KeywordFacts.YES);
        assertThat(value("Rowerownia, szatnia i prysznic dla rowerzystów", GroomingFacts.BATH_POINT)).isEqualTo("?");
        assertThat(value("W budynku prysznice i siłownia", GroomingFacts.BATH_POINT)).isEqualTo("?");
    }

    @Test
    void animalsWelcomeOrBanned() {
        assertThat(value("Biuro przyjazne zwierzętom", GroomingFacts.ANIMALS)).isEqualTo(GroomingFacts.ALLOWED);
        assertThat(value("Możliwość wprowadzania zwierząt", GroomingFacts.ANIMALS)).isEqualTo(GroomingFacts.ALLOWED);
        assertThat(value("Właściciel nie zgadza się na zwierzęta", GroomingFacts.ANIMALS)).isEqualTo(GroomingFacts.BANNED);
        assertThat(value("Zakaz wprowadzania psów", GroomingFacts.ANIMALS)).isEqualTo(GroomingFacts.BANNED);
    }

    @Test
    void groomingNamedForTheUnitNotForTheNeighbours() {
        assertThat(value("Idealny pod kosmetykę, fryzjerstwo, pielęgnację psów", GroomingFacts.GROOMING)).isEqualTo(KeywordFacts.YES);
        assertThat(value("Wcześniej działał tu salon strzyżenia psów", GroomingFacts.GROOMING)).isEqualTo(KeywordFacts.YES);
        assertThat(value("Dawny salon groomerski", GroomingFacts.GROOMING)).isEqualTo(KeywordFacts.YES);
        assertThat(value("W pobliżu: Lidl, bank, apteka, fryzjer, weterynarz", GroomingFacts.GROOMING)).isEqualTo("?");
        assertThat(value("W sąsiedztwie gabinet weterynaryjny", GroomingFacts.GROOMING)).isEqualTo("?");
        assertThat(value("8 km do ogrodu zoologicznego", GroomingFacts.GROOMING)).isEqualTo("?");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "Lokal nie posiada klimatyzacji.; airConditioning; nie", "Klimatyzacji nie ma.; airConditioning; nie",
            "Klimatyzacja niedostępna.; airConditioning; nie", "Lokal nie jest klimatyzowany.; airConditioning; nie",
            "Brak płytek na podłodze.; flooring; ?", "Prysznica brak.; bathPoint; ?", "Nie ma prysznica.; bathPoint; ?",
            "Zwierzęta niedozwolone.; animals; banned", "Właściciel nie wyraża zgody na zwierzęta.; animals; banned",
            "Nie dla gastronomii i zwierząt.; animals; banned", "Nie nadaje się na salon groomerski.; grooming; ?",
            "Brak możliwości prowadzenia groomingu.; grooming; ?"})
    void negationInPolish(String text, String fact, String expected) {
        assertThat(value(text, fact)).isEqualTo(expected);
    }

    @Test
    void silentAdHasNoFacts() {
        assertThat(GroomingFacts.of("Lokal 40 m2 do wynajęcia od zaraz.")).isEqualTo(Map.of());
    }
}
