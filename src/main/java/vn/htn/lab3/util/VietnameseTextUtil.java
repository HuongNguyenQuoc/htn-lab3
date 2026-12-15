package vn.htn.lab3.util;

import java.text.Normalizer;
import java.util.regex.Pattern;

public final class VietnameseTextUtil {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_PRINTABLE_ASCII = Pattern.compile("[^\\x20-\\x7E]");

    private VietnameseTextUtil() {
    }

    public static String toAscii(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String replaced = input
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .replace('–', '-')
                .replace('—', '-')
                .replace('“', '"')
                .replace('”', '"')
                .replace('‘', '\'')
                .replace('’', '\'');
        String normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        String withoutDiacritics = COMBINING_MARKS.matcher(normalized).replaceAll("");
        return NON_PRINTABLE_ASCII.matcher(withoutDiacritics).replaceAll(" ")
                .replaceAll("\\s{2,}", " ")
                .trim();
    }
}
