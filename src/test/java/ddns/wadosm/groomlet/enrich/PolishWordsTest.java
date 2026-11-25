package ddns.wadosm.groomlet.enrich;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PolishWordsTest {

    @ParameterizedTest
    @CsvSource({
            "wody, woda", "wodą, woda", "Wodzie, woda", "psów, pies", "psem, pies", "kotów, kot", "zwierzętami, zwierze",
            "płytkami, plytka", "terakotą, terakota", "wykładziną, wykladzina", "drugim, drugi", "dwóch, dwa",
            "ciepłej, cieply", "bojlerem, bojler", "prysznicem, prysznic", "groomingu, grooming", "groomerskiego, grooming",
            "plytki, plytki"})
    void inflectedWordHasItsBaseForm(String written, String lemma) {
        assertThat(PolishWords.of(written)).singleElement().satisfies(word -> assertThat(word.lemmas()).contains(lemma));
    }
}
