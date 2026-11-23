package ddns.wadosm.groomlet.parse;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TextsTest {

    @Test
    void htmlBecomesMarkdownWithParagraphsListsAndEmphasis() {
        String html = "<p><strong>Lokal usługowy</strong> – na parterze,&nbsp;witryna.</p><p>Media:<br>woda<br>prąd</p>"
                + "<ul><li>WC</li><li>zaplecze 2. piętro</li></ul><p><a href=\"https://x\">kontakt</a> 1. piętro</p>";

        String markdown = Texts.htmlToMarkdown(html);

        assertThat(markdown).isEqualTo("""
                **Lokal usługowy** – na parterze, witryna.

                Media:
                woda
                prąd

                * WC
                * zaplecze 2. piętro

                kontakt 1. piętro""");
    }

    @Test
    void blankHtmlIsEmpty() {
        assertThat(Texts.htmlToMarkdown(null)).isEmpty();
        assertThat(Texts.htmlToMarkdown("  ")).isEmpty();
    }
}
