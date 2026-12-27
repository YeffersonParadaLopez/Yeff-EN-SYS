package hn.yeff.academic;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class Grading {
    private static final Pattern SPACES = Pattern.compile("(?U)\\s+");

    private Grading() {}

    /** Compara la proporción exacta. El redondeo solo se aplica al mostrar la nota. */
    static boolean passed(int correct, int total) {
        return total > 0 && correct * 100L >= total * 80L;
    }

    static boolean matches(String response, List<String> variants) {
        String normalized = normalize(response);
        return variants.stream().map(Grading::normalize).anyMatch(normalized::equals);
    }

    static String normalize(String text) {
        String collapsed = SPACES.matcher(text).replaceAll(" ").strip();
        return Normalizer.normalize(collapsed, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
