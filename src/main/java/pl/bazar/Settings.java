package pl.bazar;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

final class Settings {
    private final BazarPlugin plugin;

    long expireMillis;
    int maxListings;
    double tax;
    double minPrice;
    double maxPrice;
    String currency;
    int confirmSeconds;
    NamespacedKey blankModel;
    Set<Material> blacklist = EnumSet.noneOf(Material.class);
    String titleMain, titleProfile, titleBought, titleMine, titleExpired;

    Settings(BazarPlugin plugin) {
        this.plugin = plugin;
    }

    void load() {
        FileConfiguration c = plugin.getConfig();
        expireMillis = (long) (c.getDouble("settings.expire-hours", 48) * 3_600_000L);
        maxListings = c.getInt("settings.max-listings", 10);
        tax = c.getDouble("settings.tax-percent", 5.0);
        minPrice = c.getDouble("settings.min-price", 1.0);
        maxPrice = c.getDouble("settings.max-price", 1_000_000_000.0);
        currency = c.getString("settings.currency", "$");
        confirmSeconds = c.getInt("settings.confirm-seconds", 5);
        blankModel = NamespacedKey.fromString(c.getString("settings.blank-item-model", "bazar:blank"));
        blacklist = EnumSet.noneOf(Material.class);
        for (String s : c.getStringList("settings.blacklist")) {
            Material m = Material.matchMaterial(s.toUpperCase(Locale.ROOT));
            if (m != null) blacklist.add(m);
        }
        titleMain = c.getString("titles.main", "");
        titleProfile = c.getString("titles.profile", "");
        titleBought = c.getString("titles.bought", "");
        titleMine = c.getString("titles.mine", "");
        titleExpired = c.getString("titles.expired", "");
    }

    String icon(String key) {
        return plugin.getConfig().getString("icons." + key, "");
    }

    String message(String key) {
        return plugin.getConfig().getString("messages." + key, key);
    }
}
