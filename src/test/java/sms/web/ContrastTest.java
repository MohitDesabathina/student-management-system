package sms.web;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Placeholder text is the only label some fields show, so it must be readable (WCAG AA, 4.5:1). */
class ContrastTest {
    private static final Pattern VARIABLE = Pattern.compile("--([a-z-]+): #([0-9a-f]{6});");
    private static final Pattern PLACEHOLDER =
            Pattern.compile("::placeholder \\{ color: var\\(--([a-z-]+)\\); opacity: 1; }");

    private static double luminance(String hex) {
        double total = 0;
        double[] weights = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double channel = Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16) / 255.0;
            total += weights[i]
                    * (channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4));
        }
        return total;
    }

    private static Map<String, String> variables(String css) {
        Map<String, String> found = new HashMap<>();
        Matcher matcher = VARIABLE.matcher(css);
        while (matcher.find()) {
            found.put(matcher.group(1), matcher.group(2));
        }
        return found;
    }

    @Test
    void placeholdersContrastWithTheirFieldInLightAndDark() throws IOException {
        String css;
        try (InputStream in = ContrastTest.class.getResourceAsStream("/style.css")) {
            css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher rule = PLACEHOLDER.matcher(css);
        // Left to the browser, the colour is its own and cannot be checked.
        assertTrue(rule.find(), "no placeholder colour is set");
        int dark = css.indexOf("@media (prefers-color-scheme: dark)");
        Map<String, String> light = variables(css.substring(0, dark));
        Map<String, String> night = variables(css.substring(dark));

        for (Map<String, String> theme : java.util.List.of(light, night)) {
            double text = luminance(theme.get(rule.group(1)));
            double field = luminance(theme.get("surface"));
            double ratio = (Math.max(text, field) + 0.05) / (Math.min(text, field) + 0.05);
            assertTrue(ratio >= 4.5, "contrast " + ratio);
        }
    }
}
