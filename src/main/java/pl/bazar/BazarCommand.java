package pl.bazar;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class BazarCommand implements CommandExecutor, TabCompleter {
    private final BazarPlugin plugin;

    BazarCommand(BazarPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("bazar.admin")) {
                sender.sendMessage(Lang.msg("no-permission"));
                return true;
            }
            plugin.reloadAll();
            sender.sendMessage(Lang.msg("reloaded"));
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Lang.msg("player-only"));
            return true;
        }
        if (!p.hasPermission("bazar.use")) {
            p.sendMessage(Lang.msg("no-permission"));
            return true;
        }
        if (plugin.economy() == null) {
            p.sendMessage(Lang.msg("no-economy"));
            return true;
        }
        GuiManager gui = plugin.gui();
        if (args.length >= 1) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("sprzedaj") || sub.equals("wystaw") || sub.equals("sell")) {
                if (args.length < 2) {
                    p.sendMessage(Lang.msg("sell-usage"));
                    return true;
                }
                Double price = Fmt.parsePrice(args[1]);
                if (price == null) {
                    p.sendMessage(Lang.msg("price-invalid"));
                    return true;
                }
                gui.createListing(p, price, null);
                return true;
            }
            if (sub.equals("szukaj") || sub.equals("search")) {
                String q = args.length >= 2 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : "";
                gui.setQuery(p, q);
                gui.openMain(p, 0);
                return true;
            }
        }
        gui.openMain(p, 0);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("sprzedaj", "szukaj", "reload")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
        }
        return out;
    }
}
