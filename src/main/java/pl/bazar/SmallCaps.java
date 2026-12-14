package pl.bazar;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Zamiana tekstu na small caps z pominięciem kodów kolorów i placeholderów. */
final class SmallCaps {
    private static final Map<Character, Character> MAP = new HashMap<>();
    static {
        String from = "\u0061\u0062\u0063\u0064\u0065\u0066\u0067\u0068\u0069\u006a\u006b\u006c\u006d\u006e\u006f\u0070\u0071\u0072\u0073\u0074\u0075\u0076\u0077\u0078\u0079\u007a\u0105\u0107\u0119\u0142\u0144\u00f3\u015b\u017a\u017c";
        String to = "\u1d00\u0299\u1d04\u1d05\u1d07\ua730\u0262\u029c\u026a\u1d0a\u1d0b\u029f\u1d0d\u0274\u1d0f\u1d18\u01eb\u0280\ua731\u1d1b\u1d1c\u1d20\u1d21\u0078\u028f\u1d22\u1d00\u1d04\u1d07\u029f\u0274\u1d0f\ua731\u1d22\u1d22";
        for (int i = 0; i < from.length(); i++) {
            MAP.put(from.charAt(i), to.charAt(i));
        }
    }

    // &#rrggbb, &x, §x, {placeholder}, %papi%, `tekst surowy`
    private static final Pattern PROTECT = Pattern.compile(
            "&#[0-9a-fA-F]{6}|[&\\u00a7][0-9a-fk-orA-FK-OR]|\\{[a-zA-Z_0-9]+\\}|%[^%\\s]+%|`[^`]*`");

    private SmallCaps() {}

    static String convert(String s) {
        if (s == null || s.isEmpty()) return "";
        Matcher m = PROTECT.matcher(s);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(conv(s.substring(last, m.start())));
            String g = m.group();
            if (g.startsWith("`")) {
                sb.append(g, 1, g.length() - 1);
            } else {
                sb.append(g);
            }
            last = m.end();
        }
        sb.append(conv(s.substring(last)));
        return sb.toString();
    }

    private static String conv(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            Character r = MAP.get(Character.toLowerCase(c));
            sb.append(r != null ? r : c);
        }
        return sb.toString();
    }
}
