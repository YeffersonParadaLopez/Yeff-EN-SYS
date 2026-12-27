package hn.yeff.academic;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class Grading {
    private static final Pattern SPACES = Pattern.compile("(?U)\\s+");
    private static final Pattern PUNCTUATION = Pattern.compile("\\p{P}+");
    private static final Rules DEFAULT = new Rules(false, true, false);

    private Grading() {}

    static boolean passed(int correct, int total) {
        return total > 0 && correct * 100L >= total * 80L;
    }

    static boolean matches(String response, List<String> variants) {
        return DEFAULT.matches(response, variants);
    }

    static String normalize(String text) {
        return DEFAULT.normalize(text);
    }

    record Rules(boolean caseSensitive, boolean punctuationSensitive, boolean spaceSensitive) {
        String normalize(String text) {
            String value = Normalizer.normalize(text, Normalizer.Form.NFC);
            if (!punctuationSensitive) value = PUNCTUATION.matcher(value).replaceAll("");
            if (!spaceSensitive) value = SPACES.matcher(value).replaceAll(" ").strip();
            return caseSensitive ? value : value.toLowerCase(Locale.ROOT);
        }

        boolean matches(String response, List<String> variants) {
            String normalized = normalize(response);
            return variants.stream().map(this::normalize).anyMatch(normalized::equals);
        }
    }
}
