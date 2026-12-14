package pl.bazar;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Okienko wpisywania tekstu na tabliczce (tymczasowy znak nad graczem). */
final class SignInput implements Listener {

    interface Callback {
        void done(Player player, String text);
    }

    private static final class Session {
        Block block;
        BlockState old;
        Callback callback;
        BukkitTask timeout;
    }

    private static final int[] OFFSETS = {3, 4, 5, 6, -2, -3};

    private final BazarPlugin plugin;
    private final Map<UUID, Session> sessions = new HashMap<>();

    SignInput(BazarPlugin plugin) {
        this.plugin = plugin;
    }

    /** @return false, jeśli nie znaleziono wolnego miejsca na tabliczkę */
    boolean open(Player p, List<String> lines, Callback callback) {
        cancel(p.getUniqueId());
        Block b = findFree(p);
        if (b == null) return false;

        BlockState old = b.getState();
        b.setType(Material.OAK_SIGN, false);
        BlockState st = b.getState();
        if (!(st instanceof Sign sign)) {
            old.update(true, false);
            return false;
        }
        SignSide side = sign.getSide(Side.FRONT);
        for (int i = 0; i < 4; i++) {
            String line = i < lines.size() ? lines.get(i) : "";
            side.line(i, Component.text(line));
        }
        sign.update(true, false);

        Session s = new Session();
        s.block = b;
        s.old = old;
        s.callback = callback;
        final UUID id = p.getUniqueId();
        s.timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> cancel(id), 20L * 90L);
        sessions.put(id, s);

        Sign fresh = (Sign) b.getState();
        p.openSign(fresh);
        return true;
    }

    private Block findFree(Player p) {
        World w = p.getWorld();
        int x = p.getLocation().getBlockX();
        int y = p.getLocation().getBlockY();
        int z = p.getLocation().getBlockZ();
        for (int dy : OFFSETS) {
            int ty = y + dy;
            if (ty < w.getMinHeight() || ty >= w.getMaxHeight()) continue;
            Block b = w.getBlockAt(x, ty, z);
            if (b.getType().isAir()) return b;
        }
        return null;
    }

    void cancel(UUID id) {
        Session s = sessions.remove(id);
        if (s == null) return;
        if (s.timeout != null) s.timeout.cancel();
        restore(s);
    }

    void cancelAll() {
        for (UUID id : new ArrayList<>(sessions.keySet())) cancel(id);
    }

    private void restore(Session s) {
        s.old.update(true, false);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSign(SignChangeEvent e) {
        final Player p = e.getPlayer();
        Session s = sessions.get(p.getUniqueId());
        if (s == null || !s.block.equals(e.getBlock())) return;

        e.setCancelled(true);
        sessions.remove(p.getUniqueId());
        if (s.timeout != null) s.timeout.cancel();

        List<Component> lines = e.lines();
        String text = "";
        if (!lines.isEmpty() && lines.get(0) != null) {
            text = Text.plain(lines.get(0)).trim();
        }
        final String result = text;
        final Session session = s;
        Bukkit.getScheduler().runTask(plugin, () -> {
            restore(session);
            session.callback.done(p, result);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cancel(e.getPlayer().getUniqueId());
    }
}
