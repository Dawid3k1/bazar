package pl.bazar;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/** Przechowuje oferty, kupione i wygasłe przedmioty. Wszystko na głównym wątku. */
final class ListingManager {
    private final BazarPlugin plugin;
    private final File file;
    private final Object writeLock = new Object();
    private BukkitTask pendingSave;

    private final Map<UUID, Listing> active = new LinkedHashMap<>();
    private final Map<UUID, LinkedHashMap<UUID, StoredItem>> bought = new HashMap<>();
    private final Map<UUID, LinkedHashMap<UUID, StoredItem>> expired = new HashMap<>();

    ListingManager(BazarPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    // ------------------------------------------------------------ oferty

    List<Listing> allListings() {
        return new ArrayList<>(active.values());
    }

    Listing getListing(UUID id) {
        return active.get(id);
    }

    List<Listing> listingsOf(UUID seller) {
        List<Listing> out = new ArrayList<>();
        for (Listing l : active.values()) {
            if (l.seller.equals(seller)) out.add(l);
        }
        out.sort(Comparator.comparingLong((Listing l) -> l.created).reversed());
        return out;
    }

    int countOf(UUID seller) {
        int n = 0;
        for (Listing l : active.values()) {
            if (l.seller.equals(seller)) n++;
        }
        return n;
    }

    void addListing(Listing l) {
        active.put(l.id, l);
        markDirty();
    }

    void removeListing(UUID id) {
        if (active.remove(id) != null) markDirty();
    }

    /** Przenosi wygasłe oferty do kosza sprzedawcy. Zwraca przeniesione oferty. */
    List<Listing> expireDue(long now) {
        List<Listing> due = new ArrayList<>();
        for (Listing l : active.values()) {
            if (l.expires <= now) due.add(l);
        }
        for (Listing l : due) {
            active.remove(l.id);
            storedMap(l.seller, false).put(l.id, new StoredItem(l.id, l.item, l.price, null, now));
        }
        if (!due.isEmpty()) markDirty();
        return due;
    }

    // ------------------------------------------------------------ kupione / wygasłe

    /** @param boughtMap true = kupione, false = wygasłe */
    Map<UUID, StoredItem> storedMap(UUID player, boolean boughtMap) {
        Map<UUID, LinkedHashMap<UUID, StoredItem>> src = boughtMap ? bought : expired;
        return src.computeIfAbsent(player, k -> new LinkedHashMap<>());
    }

    List<StoredItem> storedList(UUID player, boolean boughtMap) {
        List<StoredItem> out = new ArrayList<>(storedMap(player, boughtMap).values());
        out.sort(Comparator.comparingLong((StoredItem s) -> s.time).reversed());
        return out;
    }

    int storedCount(UUID player, boolean boughtMap) {
        return storedMap(player, boughtMap).size();
    }

    void addBought(UUID player, StoredItem s) {
        storedMap(player, true).put(s.id, s);
        markDirty();
    }

    void removeStored(UUID player, boolean boughtMap, UUID id) {
        if (storedMap(player, boughtMap).remove(id) != null) markDirty();
    }

    // ------------------------------------------------------------ zapis / odczyt

    void markDirty() {
        if (pendingSave != null) return;
        pendingSave = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            pendingSave = null;
            final String data = serialize();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(data));
        }, 40L);
    }

    void saveSync() {
        if (pendingSave != null) {
            pendingSave.cancel();
            pendingSave = null;
        }
        write(serialize());
    }

    private String serialize() {
        YamlConfiguration y = new YamlConfiguration();
        for (Listing l : active.values()) {
            String p = "listings." + l.id;
            y.set(p + ".seller", l.seller.toString());
            y.set(p + ".seller-name", l.sellerName);
            y.set(p + ".price", l.price);
            y.set(p + ".created", l.created);
            y.set(p + ".expires", l.expires);
            y.set(p + ".item", l.b64);
        }
        writeStored(y, "bought", bought);
        writeStored(y, "expired", expired);
        return y.saveToString();
    }

    private void writeStored(YamlConfiguration y, String root, Map<UUID, LinkedHashMap<UUID, StoredItem>> src) {
        for (Map.Entry<UUID, LinkedHashMap<UUID, StoredItem>> e : src.entrySet()) {
            for (StoredItem s : e.getValue().values()) {
                String p = root + "." + e.getKey() + "." + s.id;
                y.set(p + ".price", s.price);
                y.set(p + ".other", s.other);
                y.set(p + ".time", s.time);
                y.set(p + ".item", s.b64);
            }
        }
    }

    private void write(String data) {
        synchronized (writeLock) {
            try {
                File dir = file.getParentFile();
                if (!dir.exists() && !dir.mkdirs()) {
                    plugin.getLogger().warning("Nie można utworzyć folderu danych.");
                }
                File tmp = new File(dir, "data.yml.tmp");
                Files.writeString(tmp.toPath(), data, StandardCharsets.UTF_8);
                try {
                    Files.move(tmp.toPath(), file.toPath(),
                            StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ex) {
                plugin.getLogger().log(Level.SEVERE, "Nie udało się zapisać data.yml", ex);
            }
        }
    }

    void load() {
        active.clear();
        bought.clear();
        expired.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection ls = y.getConfigurationSection("listings");
        if (ls != null) {
            for (String key : ls.getKeys(false)) {
                ConfigurationSection c = ls.getConfigurationSection(key);
                if (c == null) continue;
                try {
                    ItemStack item = decode(c.getString("item"));
                    Listing l = new Listing(UUID.fromString(key), UUID.fromString(c.getString("seller", "")),
                            c.getString("seller-name", "?"), item, c.getDouble("price"),
                            c.getLong("created"), c.getLong("expires"));
                    active.put(l.id, l);
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Pominięto uszkodzoną ofertę " + key, ex);
                }
            }
        }
        readStored(y, "bought", bought);
        readStored(y, "expired", expired);
        plugin.getLogger().info("Wczytano ofert: " + active.size());
    }

    private void readStored(YamlConfiguration y, String root, Map<UUID, LinkedHashMap<UUID, StoredItem>> dst) {
        ConfigurationSection rs = y.getConfigurationSection(root);
        if (rs == null) return;
        for (String pk : rs.getKeys(false)) {
            ConfigurationSection ps = rs.getConfigurationSection(pk);
            if (ps == null) continue;
            for (String ik : ps.getKeys(false)) {
                ConfigurationSection c = ps.getConfigurationSection(ik);
                if (c == null) continue;
                try {
                    StoredItem s = new StoredItem(UUID.fromString(ik), decode(c.getString("item")),
                            c.getDouble("price"), c.getString("other"), c.getLong("time"));
                    dst.computeIfAbsent(UUID.fromString(pk), k -> new LinkedHashMap<>()).put(s.id, s);
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "Pominięto uszkodzony wpis " + root + "." + pk + "." + ik, ex);
                }
            }
        }
    }

    private static ItemStack decode(String b64) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64));
    }
}
