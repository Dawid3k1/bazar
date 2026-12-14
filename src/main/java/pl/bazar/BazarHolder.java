package pl.bazar;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class BazarHolder implements InventoryHolder {
    enum Type { MAIN, PROFILE, BOUGHT, MINE, EXPIRED }

    final Type type;
    final Map<Integer, UUID> slots = new HashMap<>();
    int page;
    int pages = 1;
    private Inventory inventory;

    BazarHolder(Type type, int page) {
        this.type = type;
        this.page = page;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
