package dev.riley.disassembly;

import java.util.Locale;

/** The server sends a reason code rather than a pre-translated message. */
public enum Status {
    READY, EMPTY, NO_RECIPE, DYNAMIC, DISABLED, CONTAINER, UNKNOWN_CONTAINER, EXTRA_DATA,
    WORN_OUT, SINGLE_ENCHANTMENT, TOO_MANY, PARTIAL, NEED_BOOKS, OUTPUT_FULL,
    NEED_WHEEL, NEED_FUEL, POWERED;

    public String key() {
        return "screen.riley_disassembly." + name().toLowerCase(Locale.ROOT);
    }
}
