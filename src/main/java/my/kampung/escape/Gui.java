package my.kampung.escape;

import my.kampung.escape.Game.Role;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

final class Gui {
    static final class Admin implements InventoryHolder {
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    static final class Lock implements InventoryHolder {
        final Role role;
        Inventory inventory;
        Lock(Role role) { this.role = role; }
        @Override public Inventory getInventory() { return inventory; }
    }

    private final KampungEscape plugin;

    Gui(KampungEscape plugin) {
        this.plugin = plugin;
    }

    void openAdmin(Player p) {
        Admin holder = new Admin();
        Inventory inv = Bukkit.createInventory(holder, 36, Text.c("&6&lPanel Admin &2Tok Aki"));
        holder.inventory = inv;
        Material[] panes = {Material.ORANGE_STAINED_GLASS_PANE, Material.GREEN_STAINED_GLASS_PANE, Material.BROWN_STAINED_GLASS_PANE};
        for (int i = 0; i < 36; i++) inv.setItem(i, Text.item(panes[(i / 9 + i % 9) % 3], 1, " "));
        inv.setItem(10, Text.item(Material.EMERALD_BLOCK, 1, "&a&lMula Cabaran (2 Pemain)"));
        inv.setItem(11, Text.item(Material.REDSTONE_BLOCK, 1, "&c&lTamat & Reset Bilik"));
        inv.setItem(13, Text.item(Material.DARK_OAK_DOOR, 1, "&6&lBina Peta Rumah Kampung (64x28)"));
        inv.setItem(14, Text.item(Material.BARRIER, 1, "&4&lPadam Peta (Undo)"));
        inv.setItem(16, Text.item(Material.LEVER, 1, "&e&lMod Ujian Admin (Solo / Swap Sisi)",
                plugin.testMode ? "&aAKTIF" : "&cTIDAK AKTIF", "&7Guna /escape swap semasa bermain"));
        inv.setItem(20, Text.item(Material.IRON_DOOR, 1, "&b&lLangkau Bilik (Skip Room)"));
        inv.setItem(22, Text.item(Material.CLOCK, 1, "&e&lUbah Masa Had", "&7Kini: " + plugin.getConfig().getInt("minutes", 15) + " minit"));
        inv.setItem(24, Text.item(Material.GOLDEN_APPLE, 1, "&d&lPulihkan Nyawa (3/3)"));
        inv.setItem(31, Text.item(Material.COMPASS, 1, "&f&lSet Lobi Utama", "&7Simpan lokasi anda"));
        p.openInventory(inv);
    }

    /** Dipanggil pada tick seterusnya selepas klik. */
    void adminClick(Player p, int slot) {
        if (!p.hasPermission("kampungescape.admin")) return;
        switch (slot) {
            case 10 -> { p.closeInventory(); plugin.startFromQueue(p); }
            case 11 -> { p.closeInventory(); plugin.game.stop("&cPermainan direset."); }
            case 13 -> { p.closeInventory(); plugin.builder.build(p); }
            case 14 -> { p.closeInventory(); plugin.builder.undo(p); }
            case 16 -> { plugin.testMode = !plugin.testMode; openAdmin(p); }
            case 20 -> { p.closeInventory(); plugin.game.skip(p); }
            case 22 -> {
                int m = plugin.getConfig().getInt("minutes", 15);
                plugin.game.setMinutes(m == 10 ? 15 : m == 15 ? 20 : 10);
                openAdmin(p);
            }
            case 24 -> plugin.game.restoreLives();
            case 31 -> plugin.setLobby(p);
            default -> { }
        }
    }
}
