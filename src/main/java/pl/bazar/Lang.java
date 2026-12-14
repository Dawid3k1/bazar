package pl.bazar;

import net.kyori.adventure.text.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Szablony tekstów: small caps + ikonki + placeholdery. */
final class Lang {
    private static final Pattern ICON = Pattern.compile("\\{i_([a-z]+)\\}");

    private Lang() {}

    static String fill(String template, String... kv) {
        String s = SmallCaps.convert(template);
        Matcher m = ICON.matcher(s);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String icon = BazarPlugin.get().settings().icon(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement("&f" + icon));
        }
        m.appendTail(sb);
        s = sb.toString();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String v = kv[i + 1] == null ? "" : kv[i + 1].replace("&", "");
            s = s.replace("{" + kv[i] + "}", v);
        }
        return s;
    }

    static Component c(String template, String... kv) {
        return Text.comp(fill(template, kv));
    }

    /** Wiadomość z config.yml (messages.<key>) z prefiksem. */
    static Component msg(String key, String... kv) {
        Settings st = BazarPlugin.get().settings();
        return Text.comp(fill(st.message("prefix") + st.message(key), kv));
    }

    static Component msgNoPrefix(String key, String... kv) {
        return Text.comp(fill(BazarPlugin.get().settings().message(key), kv));
    }
}
