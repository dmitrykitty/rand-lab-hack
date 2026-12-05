package pl.eppka.crm.api;

/**
 * Text rules shared by validators. Length is counted in Unicode code points and "whitespace" is the full Unicode set
 * (including no-break spaces), so limits behave the same as in the legacy implementation.
 */
public final class Texts {

    private Texts() {
    }

    public static boolean isSpace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || codePoint == 0x85;
    }

    public static String strip(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isSpace(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > start && isSpace(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return text.substring(start, end);
    }

    public static String removeSpaces(String text) {
        StringBuilder result = new StringBuilder(text.length());
        text.codePoints().filter(cp -> !isSpace(cp)).forEach(result::appendCodePoint);
        return result.toString();
    }

    public static int length(String text) {
        return text.codePointCount(0, text.length());
    }

    public static boolean containsNul(String text) {
        return text.indexOf('\0') >= 0;
    }
}
