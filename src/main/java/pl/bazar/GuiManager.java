package pl.bazar;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class GuiManager {
    static final int PAGE = 45;

    private final BazarPlugin plugin;
    private final SignInput sign;
    private final Map<UUID, PlayerState> states = new HashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();

    private static final class PlayerState {
        SortMode sort = SortMode.NEWEST;
        String query = "";
    }

    private record Pending(UUID id, long time) {}

    private record Row(UUID id, ItemStack icon) {}

    GuiManager(BazarPlugin plugin, SignInput sign) {
        this.plugin = plugin;
        this.sign = sign;
    }

    private ListingManager mgr() {
        return plugin.manager();
    }

    private PlayerState state(Player p) {
        return states.computeIfAbsent(p.getUniqueId(), k -> new PlayerState());
    }

    void forget(UUID id) {
        states.remove(id);
        pending.remove(id);
        lastClick.remove(id);
    }

    void setQuery(Player p, String q) {
        state(p).query = q == null ? "" : q;
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    private static Component title(String s) {
        return Component.text(s).color(NamedTextColor.WHITE);
    }

    // ------------------------------------------------------------ itemy pomocnicze

    /** Niewidzialny item z tooltipem (leży nad narysowanym przyciskiem). */
    private ItemStack blank(String nameTpl, List<String> loreTpl, String... kv) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta m = it.getItemMeta();
        if (plugin.settings().blankModel != null) m.setItemModel(plugin.settings().blankModel);
        m.displayName(Lang.c(nameTpl, kv));
        List<Component> lore = new ArrayList<>();
        for (String l : loreTpl) lore.add(Lang.c(l, kv));
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    static String itemName(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        String n = null;
        if (m != null && m.hasDisplayName()) n = Text.plain(m.displayName());
        if (n == null || n.isBlank()) n = it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return it.getAmount() + "x " + n;
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replace('_', ' ').trim();
    }

    private static boolean matches(Listing l, String query) {
        if (query == null || query.isBlank()) return true;
        StringBuilder hay = new StringBuilder(l.item.getType().name()).append(' ').append(l.sellerName);
        ItemMeta m = l.item.getItemMeta();
        if (m != null) {
            if (m.hasDisplayName()) hay.append(' ').append(Text.plain(m.displayName()));
            List<Component> lore = m.lore();
            if (lore != null) {
                for (Component c : lore) hay.append(' ').append(Text.plain(c));
            }
        }
        return norm(hay.toString()).contains(norm(query));
    }

    private static boolean canFit(Player p, ItemStack it) {
        int need = it.getAmount();
        for (ItemStack s : p.getInventory().getStorageContents()) {
            if (s == null || s.getType().isAir()) {
                need -= it.getMaxStackSize();
            } else if (s.isSimilar(it)) {
                need -= Math.max(0, s.getMaxStackSize() - s.getAmount());
            }
            if (need <= 0) return true;
        }
        return need <= 0;
    }

    private void give(Player p, ItemStack it) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(it.clone());
        for (ItemStack rest : left.values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), rest);
        }
    }

    private void ui(Player p) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    private void no(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
    }

    private void ok(Player p) {
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1f);
    }

    // ------------------------------------------------------------ otwieranie

    void openMain(Player p) {
        openMain(p, 0);
    }

    void openMain(Player p, int page) {
        BazarHolder h = new BazarHolder(BazarHolder.Type.MAIN, page);
        Inventory inv = Bukkit.createInventory(h, 54, title(plugin.settings().titleMain));
        h.setInventory(inv);
        fillMain(p, h);
        p.openInventory(inv);
    }

    void openProfile(Player p) {
        BazarHolder h = new BazarHolder(BazarHolder.Type.PROFILE, 0);
        Inventory inv = Bukkit.createInventory(h, 9, title(plugin.settings().titleProfile));
        h.setInventory(inv);
        fillProfile(p, h);
        p.openInventory(inv);
    }

    void openList(Player p, BazarHolder.Type type, int page) {
        Settings st = plugin.settings();
        String t = switch (type) {
            case BOUGHT -> st.titleBought;
            case MINE -> st.titleMine;
            default -> st.titleExpired;
        };
        BazarHolder h = new BazarHolder(type, page);
        Inventory inv = Bukkit.createInventory(h, 54, title(t));
        h.setInventory(inv);
        fillList(p, h);
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ główne GUI

    private void fillMain(Player p, BazarHolder h) {
        Inventory inv = h.getInventory();
        inv.clear();
        h.slots.clear();
        PlayerState st = state(p);

        List<Listing> all = new ArrayList<>();
        for (Listing l : mgr().allListings()) {
            if (matches(l, st.query)) all.add(l);
        }
        all.sort(st.sort.comparator());

        h.pages = Math.max(1, (all.size() + PAGE - 1) / PAGE);
        if (h.page >= h.pages) h.page = h.pages - 1;
        if (h.page < 0) h.page = 0;

        int from = h.page * PAGE;
        for (int i = 0; i < PAGE && from + i < all.size(); i++) {
            Listing l = all.get(from + i);
            inv.setItem(i, listingIcon(l, p));
            h.slots.put(i, l.id);
        }

        inv.setItem(45, blank("{i_seller} &e&lprofil",
                List.of("&7twoje oferty, kupione i wygasłe", "&7przedmioty w jednym miejscu.", "", "&eklik &7- otwórz profil")));
        inv.setItem(46, blank(h.page > 0 ? "{i_left} &apoprzednia strona" : "{i_left} &8poprzednia strona",
                List.of()));
        inv.setItem(47, blank("&7strona &f{page}&7/&f{pages}", List.of("&7ofert: &f{count}"),
                "page", String.valueOf(h.page + 1), "pages", String.valueOf(h.pages), "count", String.valueOf(all.size())));
        inv.setItem(48, blank(h.page < h.pages - 1 ? "{i_right} &anastępna strona" : "{i_right} &8następna strona",
                List.of()));

        inv.setItem(49, blank("{i_plus} &6&lwystaw przedmiot",
                List.of("&7trzymaj przedmiot w ręku i kliknij.", "",
                        "&7prowizja: &e{tax}%", "&7twoje oferty: &f{used}&7/&f{max}", "&7czas oferty: &f{time}"),
                "tax", Fmt.number(plugin.settings().tax),
                "used", String.valueOf(mgr().countOf(p.getUniqueId())),
                "max", String.valueOf(plugin.settings().maxListings),
                "time", Fmt.duration(plugin.settings().expireMillis)));

        List<String> sortLore = new ArrayList<>();
        sortLore.add("");
        for (SortMode m : SortMode.values()) {
            sortLore.add(m == st.sort ? "{i_marker} &a" + m.label : "  &7" + m.label);
        }
        sortLore.add("");
        sortLore.add("&eklik &7- następny tryb");
        sortLore.add("&eppm &7- poprzedni tryb");
        inv.setItem(50, blank("{i_swap} &9&lsortowanie", sortLore));

        List<String> searchLore = new ArrayList<>();
        searchLore.add(st.query.isEmpty() ? "&7filtr: &8brak" : "&7filtr: &f{query}");
        searchLore.add("");
        searchLore.add("&eklik &7- wpisz szukaną frazę");
        searchLore.add("&eppm &7- wyczyść filtr");
        inv.setItem(52, blank("{i_info} &b&lwyszukiwarka", searchLore, "query", st.query));

        inv.setItem(53, blank("{i_cross} &c&lwyjdź", List.of()));
    }

    private ItemStack listingIcon(Listing l, Player viewer) {
        ItemStack it = l.item.clone();
        ItemMeta m = it.getItemMeta();
        List<Component> lore = new ArrayList<>();
        if (m.lore() != null) lore.addAll(m.lore());
        lore.add(Component.empty());
        lore.add(Lang.c("{i_price} &7cena: &e{price}", "price", Fmt.money(l.price)));
        lore.add(Lang.c("{i_seller} &7sprzedający: &f{seller}", "seller", l.sellerName));
        lore.add(Lang.c("{i_time} &7pozostało: &f{time}", "time",
                Fmt.duration(l.expires - System.currentTimeMillis())));
        lore.add(Component.empty());
        if (l.seller.equals(viewer.getUniqueId())) {
            lore.add(Lang.c("&8to twoja oferta"));
        } else {
            lore.add(Lang.c("&eklik &7- kup przedmiot"));
        }
        m.lore(lore);
        it.setItemMeta(m);
        return it;
    }

    // ------------------------------------------------------------ profil

    private void fillProfile(Player p, BazarHolder h) {
        Inventory inv = h.getInventory();
        inv.clear();
        UUID id = p.getUniqueId();

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwningPlayer(p);
        sm.displayName(Text.comp("&e&l" + p.getName()));
        Economy eco = plugin.economy();
        String bal = eco == null ? "-" : Fmt.money(eco.getBalance(p));
        List<Component> lore = new ArrayList<>();
        lore.add(Lang.c("{i_price} &7saldo: &e{bal}", "bal", bal));
        lore.add(Lang.c("{i_plus} &7aktywne oferty: &f{n}&7/&f{max}",
                "n", String.valueOf(mgr().countOf(id)), "max", String.valueOf(plugin.settings().maxListings)));
        lore.add(Lang.c("{i_gift} &7do odebrania: &f{n}", "n", String.valueOf(mgr().storedCount(id, true))));
        lore.add(Lang.c("{i_warn} &7wygasłe: &f{n}", "n", String.valueOf(mgr().storedCount(id, false))));
        sm.lore(lore);
        head.setItemMeta(sm);
        inv.setItem(2, head);

        inv.setItem(3, blank("{i_gift} &d&lkupione", List.of("&7przedmioty, które kupiłeś.", "&7do odebrania: &f{n}", "", "&eklik &7- otwórz"),
                "n", String.valueOf(mgr().storedCount(id, true))));
        inv.setItem(4, blank("{i_plus} &9&lmoje oferty", List.of("&7twoje aktywne oferty.", "&7wystawione: &f{n}", "", "&eklik &7- otwórz"),
                "n", String.valueOf(mgr().countOf(id))));
        inv.setItem(5, blank("{i_warn} &5&lwygasłe", List.of("&7oferty, które wygasły.", "&7do odebrania: &f{n}", "", "&eklik &7- otwórz"),
                "n", String.valueOf(mgr().storedCount(id, false))));
        inv.setItem(6, blank("{i_cross} &c&lwróć", List.of("&7powrót do rynku.")));
    }

    // ------------------------------------------------------------ listy (kupione / moje / wygasłe)

    private List<Row> rows(Player p, BazarHolder.Type type) {
        UUID id = p.getUniqueId();
        List<Row> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        switch (type) {
            case MINE -> {
                for (Listing l : mgr().listingsOf(id)) {
                    ItemStack it = l.item.clone();
                    ItemMeta m = it.getItemMeta();
                    List<Component> lore = baseLore(m);
                    lore.add(Lang.c("{i_price} &7cena: &e{price}", "price", Fmt.money(l.price)));
                    lore.add(Lang.c("{i_time} &7pozostało: &f{time}", "time", Fmt.duration(l.expires - now)));
                    lore.add(Component.empty());
                    lore.add(Lang.c("&eklik &7- wycofaj z rynku"));
                    m.lore(lore);
                    it.setItemMeta(m);
                    out.add(new Row(l.id, it));
                }
            }
            case BOUGHT -> {
                for (StoredItem s : mgr().storedList(id, true)) {
                    ItemStack it = s.item.clone();
                    ItemMeta m = it.getItemMeta();
                    List<Component> lore = baseLore(m);
                    lore.add(Lang.c("{i_price} &7zapłacono: &e{price}", "price", Fmt.money(s.price)));
                    lore.add(Lang.c("{i_seller} &7sprzedający: &f{seller}", "seller", s.other == null ? "?" : s.other));
                    lore.add(Lang.c("{i_time} &7kupiono: &f{date}", "date", Fmt.date(s.time)));
                    lore.add(Component.empty());
                    lore.add(Lang.c("&eklik &7- odbierz"));
                    m.lore(lore);
                    it.setItemMeta(m);
                    out.add(new Row(s.id, it));
                }
            }
            default -> {
                for (StoredItem s : mgr().storedList(id, false)) {
                    ItemStack it = s.item.clone();
                    ItemMeta m = it.getItemMeta();
                    List<Component> lore = baseLore(m);
                    lore.add(Lang.c("{i_price} &7cena: &e{price}", "price", Fmt.money(s.price)));
                    lore.add(Lang.c("{i_time} &7wygasło: &f{date}", "date", Fmt.date(s.time)));
                    lore.add(Component.empty());
                    lore.add(Lang.c("&eklik &7- odbierz"));
                    m.lore(lore);
                    it.setItemMeta(m);
                    out.add(new Row(s.id, it));
                }
            }
        }
        return out;
    }

    private static List<Component> baseLore(ItemMeta m) {
        List<Component> lore = new ArrayList<>();
        if (m.lore() != null) lore.addAll(m.lore());
        lore.add(Component.empty());
        return lore;
    }

    private void fillList(Player p, BazarHolder h) {
        Inventory inv = h.getInventory();
        inv.clear();
        h.slots.clear();
        List<Row> rows = rows(p, h.type);
        h.pages = Math.max(1, (rows.size() + PAGE - 1) / PAGE);
        if (h.page >= h.pages) h.page = h.pages - 1;
        if (h.page < 0) h.page = 0;
        int from = h.page * PAGE;
        for (int i = 0; i < PAGE && from + i < rows.size(); i++) {
            Row r = rows.get(from + i);
            inv.setItem(i, r.icon());
            h.slots.put(i, r.id());
        }

        String cat = switch (h.type) {
            case BOUGHT -> "{i_gift} &d&lkupione";
            case MINE -> "{i_plus} &9&lmoje oferty";
            default -> "{i_warn} &5&lwygasłe";
        };
        inv.setItem(45, blank(cat, List.of("&7przedmiotów: &f{n}"), "n", String.valueOf(rows.size())));
        inv.setItem(46, blank(h.page > 0 ? "{i_left} &apoprzednia strona" : "{i_left} &8poprzednia strona", List.of()));
        inv.setItem(47, blank("&7strona &f{page}&7/&f{pages}", List.of(),
                "page", String.valueOf(h.page + 1), "pages", String.valueOf(h.pages)));
        inv.setItem(48, blank(h.page < h.pages - 1 ? "{i_right} &anastępna strona" : "{i_right} &8następna strona", List.of()));
        inv.setItem(49, blank(h.type == BazarHolder.Type.MINE ? "{i_check} &a&lwycofaj wszystko" : "{i_check} &a&lodbierz wszystko",
                List.of("&7tyle, ile zmieści się w ekwipunku.", "", "&eklik &7- wykonaj")));
        inv.setItem(53, blank("{i_cross} &c&lwróć", List.of("&7powrót do profilu.")));
    }

    // ------------------------------------------------------------ obsługa kliknięć

    void handleClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof BazarHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() == null || e.getClickedInventory() != top) return;

        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < 120L) return;
        lastClick.put(p.getUniqueId(), now);

        int slot = e.getRawSlot();
        ClickType click = e.getClick();
        switch (h.type) {
            case MAIN -> clickMain(p, h, slot, click);
            case PROFILE -> clickProfile(p, slot);
            default -> clickList(p, h, slot);
        }
    }

    private void clickMain(Player p, BazarHolder h, int slot, ClickType click) {
        UUID id = h.slots.get(slot);
        if (id != null) {
            tryBuy(p, h, id);
            return;
        }
        PlayerState st = state(p);
        switch (slot) {
            case 45 -> {
                ui(p);
                later(() -> openProfile(p));
            }
            case 46 -> {
                if (h.page > 0) {
                    h.page--;
                    fillMain(p, h);
                    ui(p);
                } else {
                    p.sendMessage(Lang.msg("first-page"));
                }
            }
            case 48 -> {
                if (h.page < h.pages - 1) {
                    h.page++;
                    fillMain(p, h);
                    ui(p);
                } else {
                    p.sendMessage(Lang.msg("last-page"));
                }
            }
            case 49 -> startSell(p);
            case 50 -> {
                st.sort = click.isRightClick() ? st.sort.prev() : st.sort.next();
                h.page = 0;
                fillMain(p, h);
                ui(p);
            }
            case 52 -> {
                if (click.isRightClick()) {
                    st.query = "";
                    h.page = 0;
                    fillMain(p, h);
                    ui(p);
                    p.sendMessage(Lang.msg("search-cleared"));
                } else {
                    startSearch(p, st.query);
                }
            }
            case 53 -> {
                ui(p);
                later(p::closeInventory);
            }
            default -> { }
        }
    }

    private void clickProfile(Player p, int slot) {
        switch (slot) {
            case 3 -> { ui(p); later(() -> openList(p, BazarHolder.Type.BOUGHT, 0)); }
            case 4 -> { ui(p); later(() -> openList(p, BazarHolder.Type.MINE, 0)); }
            case 5 -> { ui(p); later(() -> openList(p, BazarHolder.Type.EXPIRED, 0)); }
            case 6 -> { ui(p); later(() -> openMain(p, 0)); }
            default -> { }
        }
    }

    private void clickList(Player p, BazarHolder h, int slot) {
        UUID id = h.slots.get(slot);
        if (id != null) {
            if (h.type == BazarHolder.Type.MINE) {
                withdraw(p, id);
            } else {
                claim(p, h.type == BazarHolder.Type.BOUGHT, id);
            }
            fillList(p, h);
            return;
        }
        switch (slot) {
            case 46 -> {
                if (h.page > 0) { h.page--; fillList(p, h); ui(p); }
                else p.sendMessage(Lang.msg("first-page"));
            }
            case 48 -> {
                if (h.page < h.pages - 1) { h.page++; fillList(p, h); ui(p); }
                else p.sendMessage(Lang.msg("last-page"));
            }
            case 49 -> {
                claimAll(p, h);
                fillList(p, h);
            }
            case 53 -> { ui(p); later(() -> openProfile(p)); }
            default -> { }
        }
    }

    // ------------------------------------------------------------ zakup

    private void tryBuy(Player p, BazarHolder h, UUID id) {
        Listing l = mgr().getListing(id);
        if (l == null) {
            p.sendMessage(Lang.msg("listing-gone"));
            no(p);
            fillMain(p, h);
            return;
        }
        if (l.seller.equals(p.getUniqueId())) {
            p.sendMessage(Lang.msg("own-listing"));
            no(p);
            return;
        }
        long now = System.currentTimeMillis();
        Pending pd = pending.get(p.getUniqueId());
        if (pd == null || !pd.id().equals(id) || now - pd.time() > plugin.settings().confirmSeconds * 1000L) {
            pending.put(p.getUniqueId(), new Pending(id, now));
            p.sendActionBar(Lang.c("{i_price} &eklik ponownie, aby kupić za &f{price}", "price", Fmt.money(l.price)));
            ui(p);
            return;
        }
        pending.remove(p.getUniqueId());

        Economy eco = plugin.economy();
        if (eco == null) {
            p.sendMessage(Lang.msg("no-economy"));
            no(p);
            return;
        }
        if (!eco.has(p, l.price)) {
            p.sendMessage(Lang.msg("not-enough-money", "price", Fmt.money(l.price)));
            no(p);
            return;
        }
        EconomyResponse r = eco.withdrawPlayer(p, l.price);
        if (!r.transactionSuccess()) {
            p.sendMessage(Lang.msg("not-enough-money", "price", Fmt.money(l.price)));
            no(p);
            return;
        }

        double fee = Math.round(l.price * plugin.settings().tax) / 100.0;
        double payout = l.price - fee;
        OfflinePlayer seller = Bukkit.getOfflinePlayer(l.seller);
        EconomyResponse dep = eco.depositPlayer(seller, payout);
        if (!dep.transactionSuccess()) {
            plugin.getLogger().warning("Nie udało się wypłacić " + payout + " dla " + l.sellerName + ": " + dep.errorMessage);
        }

        mgr().removeListing(id);
        mgr().addBought(p.getUniqueId(), new StoredItem(UUID.randomUUID(), l.item.clone(), l.price, l.sellerName, now));

        String name = itemName(l.item);
        p.sendMessage(Lang.msg("bought", "item", name, "price", Fmt.money(l.price)));
        ok(p);
        Player sp = Bukkit.getPlayer(l.seller);
        if (sp != null) {
            sp.sendMessage(Lang.msg("sold", "buyer", p.getName(), "item", name,
                    "payout", Fmt.money(payout), "fee", Fmt.money(fee)));
            ok(sp);
        }
        fillMain(p, h);
    }

    // ------------------------------------------------------------ odbieranie / wycofywanie

    private boolean claim(Player p, boolean bought, UUID id) {
        StoredItem s = mgr().storedMap(p.getUniqueId(), bought).get(id);
        if (s == null) {
            p.sendMessage(Lang.msg("nothing"));
            return false;
        }
        if (!canFit(p, s.item)) {
            p.sendMessage(Lang.msg("inv-full"));
            no(p);
            return false;
        }
        give(p, s.item);
        mgr().removeStored(p.getUniqueId(), bought, id);
        p.sendMessage(Lang.msg("claimed", "item", itemName(s.item)));
        ok(p);
        return true;
    }

    private boolean withdraw(Player p, UUID id) {
        Listing l = mgr().getListing(id);
        if (l == null || !l.seller.equals(p.getUniqueId())) {
            p.sendMessage(Lang.msg("listing-gone"));
            no(p);
            return false;
        }
        if (!canFit(p, l.item)) {
            p.sendMessage(Lang.msg("inv-full"));
            no(p);
            return false;
        }
        give(p, l.item);
        mgr().removeListing(id);
        p.sendMessage(Lang.msg("withdrawn", "item", itemName(l.item)));
        ok(p);
        return true;
    }

    private void claimAll(Player p, BazarHolder h) {
        int count = 0;
        if (h.type == BazarHolder.Type.MINE) {
            for (Listing l : mgr().listingsOf(p.getUniqueId())) {
                if (!canFit(p, l.item)) {
                    p.sendMessage(Lang.msg("inv-full"));
                    break;
                }
                give(p, l.item);
                mgr().removeListing(l.id);
                count++;
            }
            if (count > 0) {
                p.sendMessage(Lang.msg("withdrawn-all", "count", String.valueOf(count)));
                ok(p);
            } else {
                p.sendMessage(Lang.msg("nothing"));
            }
            return;
        }
        boolean bought = h.type == BazarHolder.Type.BOUGHT;
        for (StoredItem s : mgr().storedList(p.getUniqueId(), bought)) {
            if (!canFit(p, s.item)) {
                p.sendMessage(Lang.msg("inv-full"));
                break;
            }
            give(p, s.item);
            mgr().removeStored(p.getUniqueId(), bought, s.id);
            count++;
        }
        if (count > 0) {
            p.sendMessage(Lang.msg("claimed-all", "count", String.valueOf(count)));
            ok(p);
        } else {
            p.sendMessage(Lang.msg("nothing"));
        }
    }

    // ------------------------------------------------------------ wystawianie

    private void startSell(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            p.sendMessage(Lang.msg("hand-empty"));
            no(p);
            return;
        }
        if (plugin.settings().blacklist.contains(hand.getType())) {
            p.sendMessage(Lang.msg("blacklisted"));
            no(p);
            return;
        }
        if (mgr().countOf(p.getUniqueId()) >= plugin.settings().maxListings) {
            p.sendMessage(Lang.msg("limit-reached", "max", String.valueOf(plugin.settings().maxListings)));
            no(p);
            return;
        }
        final ItemStack snapshot = hand.clone();
        ui(p);
        later(() -> {
            p.closeInventory();
            List<String> lines = List.of("", "^^^^^^^^^^^^^^", SmallCaps.convert("wpisz cenę"), SmallCaps.convert("np. 1500 lub 2k"));
            boolean opened = sign.open(p, lines, (pl, text) -> {
                if (text.isEmpty()) {
                    pl.sendMessage(Lang.msg("cancelled"));
                } else {
                    Double price = Fmt.parsePrice(text);
                    if (price == null) {
                        pl.sendMessage(Lang.msg("price-invalid"));
                    } else {
                        createListing(pl, price, snapshot);
                    }
                }
                openMain(pl, 0);
            });
            if (!opened) {
                p.sendMessage(Lang.msg("sign-no-space"));
            }
        });
    }

    boolean createListing(Player p, double price, ItemStack snapshot) {
        Settings st = plugin.settings();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            p.sendMessage(Lang.msg("hand-empty"));
            return false;
        }
        if (snapshot != null && !hand.isSimilar(snapshot)) {
            p.sendMessage(Lang.msg("hand-changed"));
            return false;
        }
        if (st.blacklist.contains(hand.getType())) {
            p.sendMessage(Lang.msg("blacklisted"));
            return false;
        }
        if (mgr().countOf(p.getUniqueId()) >= st.maxListings) {
            p.sendMessage(Lang.msg("limit-reached", "max", String.valueOf(st.maxListings)));
            return false;
        }
        if (price < st.minPrice || price > st.maxPrice) {
            p.sendMessage(Lang.msg("price-range", "min", Fmt.money(st.minPrice), "max", Fmt.money(st.maxPrice)));
            return false;
        }
        long now = System.currentTimeMillis();
        ItemStack copy = hand.clone();
        Listing l = new Listing(UUID.randomUUID(), p.getUniqueId(), p.getName(), copy, price, now, now + st.expireMillis);
        p.getInventory().setItemInMainHand(null);
        mgr().addListing(l);
        p.sendMessage(Lang.msg("listed", "item", itemName(copy), "price", Fmt.money(price),
                "tax", Fmt.number(st.tax), "time", Fmt.duration(st.expireMillis)));
        ok(p);
        return true;
    }

    // ------------------------------------------------------------ wyszukiwanie

    private void startSearch(Player p, String current) {
        ui(p);
        later(() -> {
            p.closeInventory();
            List<String> lines = List.of(current, "^^^^^^^^^^^^^^", SmallCaps.convert("wpisz frazę"), SmallCaps.convert("np. axe"));
            boolean opened = sign.open(p, lines, (pl, text) -> {
                if (text.isEmpty()) {
                    setQuery(pl, "");
                    pl.sendMessage(Lang.msg("search-cleared"));
                } else {
                    setQuery(pl, text);
                    pl.sendMessage(Lang.msg("search-set", "query", text));
                }
                openMain(pl, 0);
            });
            if (!opened) {
                p.sendMessage(Lang.msg("sign-no-space"));
            }
        });
    }
}
