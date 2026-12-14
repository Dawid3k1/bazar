package pl.bazar;

import org.bukkit.inventory.ItemStack;

import java.util.Base64;
import java.util.UUID;

final class Listing {
    final UUID id;
    final UUID seller;
    final String sellerName;
    final ItemStack item;
    final double price;
    final long created;
    final long expires;
    final String b64;

    Listing(UUID id, UUID seller, String sellerName, ItemStack item, double price, long created, long expires) {
        this.id = id;
        this.seller = seller;
        this.sellerName = sellerName;
        this.item = item;
        this.price = price;
        this.created = created;
        this.expires = expires;
        this.b64 = Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }
}
