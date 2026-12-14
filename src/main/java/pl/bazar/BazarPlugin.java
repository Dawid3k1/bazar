package pl.bazar;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public final class BazarPlugin extends JavaPlugin {
    private static BazarPlugin instance;

    private Settings settings;
    private ListingManager manager;
    private SignInput signInput;
    private GuiManager gui;
    private Economy economy;

    static BazarPlugin get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        settings = new Settings(this);
        settings.load();

        manager = new ListingManager(this);
        manager.load();

        signInput = new SignInput(this);
        gui = new GuiManager(this, signInput);

        getServer().getPluginManager().registerEvents(signInput, this);
        getServer().getPluginManager().registerEvents(new GuiListener(this, gui), this);

        BazarCommand command = new BazarCommand(this);
        if (getCommand("rynek") != null) {
            getCommand("rynek").setExecutor(command);
            getCommand("rynek").setTabCompleter(command);
        }

        // wygasanie ofert co 30 s
        Bukkit.getScheduler().runTaskTimer(this, this::expireTick, 20L * 30L, 20L * 30L);
        getLogger().info("Bazar uruchomiony.");
    }

    @Override
    public void onDisable() {
        if (signInput != null) signInput.cancelAll();
        if (manager != null) manager.saveSync();
    }

    void reloadAll() {
        reloadConfig();
        settings.load();
    }

    private void expireTick() {
        List<Listing> due = manager.expireDue(System.currentTimeMillis());
        for (Listing l : due) {
            Player p = Bukkit.getPlayer(l.seller);
            if (p != null) {
                p.sendMessage(Lang.msg("offer-expired", "item", GuiManager.itemName(l.item)));
            }
        }
    }

    /** Ekonomia z Vault (ładowana leniwie, bo dostawca może się zarejestrować po nas). */
    Economy economy() {
        if (economy == null) {
            RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
            if (rsp != null) economy = rsp.getProvider();
        }
        return economy;
    }

    Settings settings() { return settings; }

    ListingManager manager() { return manager; }

    GuiManager gui() { return gui; }
}
