package pl.eppka.crm.rag;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A place in a regulation named in a question: "§ 7", "§ 7 pkt 2", "w 7 paragrafie", "punkt 2 paragrafu siódmego".
 *
 * @param point null when the question names only the paragraph
 */
record RegulationPlace(int paragraph, Integer point) {

    private static final Pattern HEADING_NUMBER = Pattern.compile("^§\\s*(\\d+)");

    String label() {
        return "§ " + paragraph + (point == null ? "" : " pkt " + point);
    }

    /** Whether a sentence with this paragraph heading ("§ 7. Odpowiedzialność") and point lies in this place. */
    boolean contains(String heading, Integer sentencePoint) {
        Matcher number = HEADING_NUMBER.matcher(heading == null ? "" : heading);
        return number.find() && Integer.parseInt(number.group(1)) == paragraph
                && (point == null || point.equals(sentencePoint));
    }

    /** SQL LIKE prefix of the paragraph heading: "§ 7.%" does not match "§ 17." or "§ 70.". */
    String headingPrefix() {
        return "§ " + paragraph + ".%";
    }
}
