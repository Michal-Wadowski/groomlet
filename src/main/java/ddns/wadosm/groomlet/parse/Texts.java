package ddns.wadosm.groomlet.parse;

import com.vladsch.flexmark.html2md.converter.FlexmarkHtmlConverter;
import com.vladsch.flexmark.html2md.converter.LinkConversion;
import com.vladsch.flexmark.util.data.MutableDataSet;
import lombok.extern.slf4j.Slf4j;
import net.dankito.readability4j.Article;
import net.dankito.readability4j.extended.Readability4JExtended;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
public final class Texts {

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d\\s\\u00a0]*(?:[.,]\\d+)?");
    private static final Pattern DIACRITIC_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n{3,}");
    private static final Pattern SPACES = Pattern.compile("[ \\t\\u00a0]+");
    private static final Pattern TRAILING_SPACES = Pattern.compile("[ \\t]+$", Pattern.MULTILINE);
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");
    private static final FlexmarkHtmlConverter HTML_TO_MARKDOWN = FlexmarkHtmlConverter.builder(new MutableDataSet()
            .set(FlexmarkHtmlConverter.EXTRACT_AUTO_LINKS, false)
            .set(FlexmarkHtmlConverter.EXT_INLINE_LINK, LinkConversion.TEXT)
            .set(FlexmarkHtmlConverter.EXT_INLINE_IMAGE, LinkConversion.NONE)
            .set(FlexmarkHtmlConverter.BR_AS_PARA_BREAKS, false)
            // Descriptions are read, not rendered by a strict Markdown parser: "2. piętro" stays as written
            .set(FlexmarkHtmlConverter.SKIP_CHAR_ESCAPE, true)
            // Dashes and quotes stay as the portal wrote them (not "--", "``")
            .set(FlexmarkHtmlConverter.TYPOGRAPHIC_QUOTES, false)
            .set(FlexmarkHtmlConverter.TYPOGRAPHIC_SMARTS, false)
            .set(FlexmarkHtmlConverter.SKIP_HEADING_1, false)
            .set(FlexmarkHtmlConverter.SETEXT_HEADINGS, false)
            .set(FlexmarkHtmlConverter.BR_AS_EXTRA_BLANK_LINES, false)
            .set(FlexmarkHtmlConverter.WRAP_AUTO_LINKS, false)
            .set(FlexmarkHtmlConverter.OUTPUT_UNKNOWN_TAGS, false)
            .set(FlexmarkHtmlConverter.RENDER_COMMENTS, false)
            .toImmutable()).build();

    private Texts() {
    }

    /**
     * The first number in a text as people write it in Poland: "4 950 zł" is 4950, "41,28 m²" is 41.28.
     */
    public static Optional<Double> number(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher matcher = NUMBER.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        String digits = matcher.group().replaceAll("[\\s\\u00a0]", "").replace(',', '.');
        return Optional.of(Double.parseDouble(digits));
    }

    /**
     * Lower case, without Polish diacritics, only letters and digits separated by single spaces: "Służew, ul. Wałbrzyska"
     * becomes "sluzew ul walbrzyska". The form used for keyword search and text comparison.
     */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT).replace('ł', 'l');
        String withoutMarks = DIACRITIC_MARKS.matcher(Normalizer.normalize(lower, Normalizer.Form.NFD)).replaceAll("");
        return NON_ALPHANUMERIC.matcher(withoutMarks).replaceAll(" ").strip();
    }

    /**
     * Markdown of an HTML fragment (a portal's description): paragraphs, line breaks, lists and emphasis kept, links
     * and images reduced to their text, everything else to plain text. The form stored as a listing's description,
     * shown by the app and given to the language model.
     */
    public static String htmlToMarkdown(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String markdown = HTML_TO_MARKDOWN.convert(html).replace("\u00a0", " ").replace("\r", "");
        return BLANK_LINES.matcher(TRAILING_SPACES.matcher(markdown).replaceAll("")).replaceAll("\n\n").strip();
    }

    /**
     * The main content of a whole HTML page (Mozilla's Readability, via Readability4J) as Markdown: the article without
     * navigation, scripts, footers and similar. Empty when Readability finds no content or fails on the page (it does on
     * some layouts), so callers fall back to their own extraction.
     */
    public static Optional<String> pageToMarkdown(String url, String html) {
        if (isBlank(html)) {
            return Optional.empty();
        }
        try {
            Article article = new Readability4JExtended(url, html).parse();
            return Optional.ofNullable(article.getContent()).map(Texts::htmlToMarkdown).filter(text -> !text.isBlank());
        } catch (RuntimeException e) {
            log.debug("Readability failed on {}: {}", url, e.toString());
            return Optional.empty();
        }
    }

    public static String tidy(String text) {
        String lines = SPACES.matcher(text.replace("\r", "")).replaceAll(" ")
                .lines().map(String::strip).reduce((first, second) -> first + "\n" + second).orElse("");
        return BLANK_LINES.matcher(lines).replaceAll("\n\n").strip();
    }

    public static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }
}
