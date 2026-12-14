package pl.bazar;

import org.bukkit.inventory.ItemStack;

import java.util.Base64;
import java.util.UUID;

/** Przedmiot czekający na odebranie (kupiony albo wygasły). */
final class StoredItem {
    final UUID id;
    final ItemStack item;
    final double price;
    final String other; // sprzedający (dla kupionych), może być null
    final long time;
    final String b64;

    StoredItem(UUID id, ItemStack item, double price, String other, long time) {
        this.id = id;
        this.item = item;
        this.price = price;
        this.other = other;
        this.time = time;
        this.b64 = Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }
}
