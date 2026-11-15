package ddns.wadosm.groomlet.parse;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Texts {

    private static final Pattern NUMBER = Pattern.compile("\\d[\\d\\s\\u00a0]*(?:[.,]\\d+)?");
    private static final Pattern DIACRITIC_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern BLANK_LINES = Pattern.compile("\\n{3,}");
    private static final Pattern SPACES = Pattern.compile("[ \\t\\u00a0]+");
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");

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
     * Plain text of an HTML fragment, keeping paragraphs and line breaks.
     */
    public static String htmlToText(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document document = Jsoup.parseBodyFragment(html);
        StringBuilder text = new StringBuilder();
        appendText(document.body(), text);
        return tidy(text.toString());
    }

    public static String tidy(String text) {
        String lines = SPACES.matcher(text.replace("\r", "")).replaceAll(" ")
                .lines().map(String::strip).reduce((first, second) -> first + "\n" + second).orElse("");
        return BLANK_LINES.matcher(lines).replaceAll("\n\n").strip();
    }

    public static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static void appendText(Node node, StringBuilder text) {
        for (Node child : node.childNodes()) {
            if (child instanceof TextNode textNode) {
                text.append(textNode.text());
            } else if (child instanceof Element element) {
                boolean block = element.isBlock() || element.nameIs("br");
                if (block) {
                    text.append('\n');
                }
                appendText(element, text);
                if (element.nameIs("p") || element.nameIs("div") || element.nameIs("li")) {
                    text.append('\n');
                }
            }
        }
    }
}
