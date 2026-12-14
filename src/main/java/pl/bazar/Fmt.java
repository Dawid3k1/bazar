package pl.bazar;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Fmt {
    private Fmt() {}

    static String money(double v) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.ROOT);
        s.setGroupingSeparator(' ');
        s.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.##", s).format(v) + BazarPlugin.get().settings().currency;
    }

    static String number(double v) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.ROOT);
        s.setGroupingSeparator(' ');
        s.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.##", s).format(v);
    }

    static String duration(long ms) {
        if (ms < 60_000L) return "<1m";
        long minutes = ms / 60_000L;
        long days = minutes / 1440L;
        long hours = (minutes % 1440L) / 60L;
        long mins = minutes % 60L;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + mins + "m";
        return mins + "m";
    }

    static String date(long ms) {
        return new SimpleDateFormat("dd.MM HH:mm").format(new Date(ms));
    }

    /** Parsuje cenę: 1500, 1,5k, 2k, 1.5m, 1b. Zwraca null przy błędzie. */
    static Double parsePrice(String in) {
        if (in == null) return null;
        String s = in.trim().toLowerCase(Locale.ROOT).replace(" ", "").replace(",", ".").replace("$", "");
        if (s.isEmpty()) return null;
        double mult = 1;
        char last = s.charAt(s.length() - 1);
        if (last == 'k') { mult = 1_000d; s = s.substring(0, s.length() - 1); }
        else if (last == 'm') { mult = 1_000_000d; s = s.substring(0, s.length() - 1); }
        else if (last == 'b') { mult = 1_000_000_000d; s = s.substring(0, s.length() - 1); }
        if (s.isEmpty() || !s.matches("[0-9]*\\.?[0-9]+")) return null;
        try {
            double v = Double.parseDouble(s) * mult;
            if (Double.isNaN(v) || Double.isInfinite(v)) return null;
            return Math.round(v * 100.0) / 100.0;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
