package pl.bazar;

import java.util.Comparator;

enum SortMode {
    NEWEST("najnowsze"),
    OLDEST("najstarsze"),
    PRICE_DESC("najdroższe"),
    PRICE_ASC("najtańsze");

    final String label;

    SortMode(String label) {
        this.label = label;
    }

    SortMode next() {
        SortMode[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    SortMode prev() {
        SortMode[] v = values();
        return v[(ordinal() + v.length - 1) % v.length];
    }

    Comparator<Listing> comparator() {
        return switch (this) {
            case NEWEST -> Comparator.comparingLong((Listing l) -> l.created).reversed();
            case OLDEST -> Comparator.comparingLong((Listing l) -> l.created);
            case PRICE_DESC -> Comparator.comparingDouble((Listing l) -> l.price).reversed();
            case PRICE_ASC -> Comparator.comparingDouble((Listing l) -> l.price);
        };
    }
}
