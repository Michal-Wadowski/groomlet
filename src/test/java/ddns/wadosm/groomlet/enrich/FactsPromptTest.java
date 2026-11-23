package ddns.wadosm.groomlet.enrich;

import ddns.wadosm.groomlet.Fixtures;
import ddns.wadosm.groomlet.source.Listing;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FactsPromptTest {

    private final FactsPrompt prompt = new FactsPrompt(Fixtures.properties());

    private static Listing listing(String description, String pageText) {
        return Listing.builder().source("test").externalId("1").url("u").title("Lokal 40 m²").address("Warszawa, Mokotów")
                .description(description).pageText(pageText).attributes(Map.of("Piętro", "parter")).active(true).build();
    }

    @Test
    void inputHasTheHeadingParametersDescriptionAndOnlyNewPageParagraphs() {
        String input = prompt.input(listing("Lokal z witryną.\n\nWoda i WC.", "Lokal z witryną.\nMedia: woda prąd kanalizacja\nMenu"));

        assertThat(input).isEqualTo("""
                Tytuł: Lokal 40 m²
                Adres: Warszawa, Mokotów

                Parametry:
                - Piętro: parter

                Opis:
                Lokal z witryną.

                Woda i WC.

                Ze strony ogłoszenia:
                Media: woda prąd kanalizacja""");
    }

    @Test
    void longInputIsCut() {
        String input = prompt.input(listing("x".repeat(10_000), null));

        assertThat(input).hasSizeLessThan(Fixtures.properties().llm().maxInputChars() + 5).endsWith("…");
    }

    @Test
    void replyBecomesFactsWithUnknownsAsNull() {
        OfferFacts facts = prompt.parse("""
                {"floor":"parter","use":"fryzjer/kosmetyka","useText":"dawny salon","streetEntrance":"tak","shopWindow":"nie",
                 "water":"?","sewage":"?","toilet":"tak","ventilation":"?","parking":"?","residential":"tak","noSteps":"?","notes":null}""");

        assertThat(facts.floor()).isEqualTo(OfferFacts.Floor.GROUND);
        assertThat(facts.use()).isEqualTo(OfferFacts.Use.BEAUTY);
        assertThat(facts.useText()).isEqualTo("dawny salon");
        assertThat(facts.streetEntrance()).isTrue();
        assertThat(facts.shopWindow()).isFalse();
        assertThat(facts.water()).isNull();
        assertThat(facts.notes()).isNull();
    }

    @Test
    void schemaRequiresEveryFieldAndOffersTheEnumValues() {
        Map<String, Object> schema = prompt.schema();

        assertThat((List<?>) schema.get("required")).hasSize(13);
        assertThat(schema.toString()).contains("wysoki parter", "fryzjer/kosmetyka", "?");
    }

    @Test
    void sameTextSameHashAndTheCacheKeyNamesThePromptVersion() {
        String input = prompt.input(listing("Opis", null));

        assertThat(prompt.hash(input)).isEqualTo(prompt.hash(prompt.input(listing("Opis", null))));
        assertThat(prompt.hash(input)).isNotEqualTo(prompt.hash(prompt.input(listing("Inny opis", null))));
        assertThat(prompt.cacheKey()).matches("groomlet-facts-[0-9a-f]{12}");
    }
}
