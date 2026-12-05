package pl.eppka.crm.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Splits a regulation into sentences and remembers where each one is: paragraph ("§ 3. Reklamacje"), point number
 * and character offset. Regulations look like:
 * <pre>
 * REGULAMIN WSPÓŁPRACY nr 7/2025
 * zawarty między Wykonawcą a Hydronet s.c. (Radom)
 * § 1. Definicje
 * 1. Sentence. Sentence.
 * 2. Sentence.
 * </pre>
 */
@Component
public class RegulationParser {

    private static final Pattern LINE = Pattern.compile("[^\\n]+");
    private static final Pattern PARAGRAPH = Pattern.compile("§\\s*\\d+\\..*");
    private static final Pattern POINT = Pattern.compile("(\\d+)\\.\\s+");
    /** A sentence ends with "." or ";" followed by a capital letter: "Hydronet s.c. usługę" is not split. */
    private static final Pattern SENTENCE = Pattern.compile("\\S.*?(?:[.;](?=\\s+\\p{Lu}|\\s*$)|$)");

    public record ParsedSentence(String paragraph, int point, int charOffset, String content) {
    }

    public List<ParsedSentence> parse(String regulation) {
        List<ParsedSentence> sentences = new ArrayList<>();
        if (regulation == null) {
            return sentences;
        }
        String paragraph = "Nagłówek";
        Matcher line = LINE.matcher(regulation);
        while (line.find()) {
            String text = line.group().strip();
            if (text.isEmpty()) {
                continue;
            }
            if (PARAGRAPH.matcher(text).matches()) {
                paragraph = text;
                continue;
            }
            int point = 0;
            int start = line.start() + (line.group().length() - line.group().stripLeading().length());
            Matcher pointNumber = POINT.matcher(text);
            if (pointNumber.lookingAt()) {
                point = Integer.parseInt(pointNumber.group(1));
                start += pointNumber.end();
                text = text.substring(pointNumber.end());
            }
            Matcher sentence = SENTENCE.matcher(text);
            while (sentence.find()) {
                sentences.add(new ParsedSentence(paragraph, point, start + sentence.start() + 1, sentence.group().strip()));
            }
        }
        return sentences;
    }
}
