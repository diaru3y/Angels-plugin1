package me.angels;

import java.util.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** Status bar above the hotbar and the /angel menu. */
public class Hud implements Listener {
    private static class Menu implements InventoryHolder {
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    private final AngelPlugin plugin;
    private final Set<UUID> hidden = new HashSet<>();

    public Hud(AngelPlugin plugin) {
        this.plugin = plugin;
        plugin.every(10, () -> Bukkit.getOnlinePlayers().forEach(this::show));
    }

    public void toggle(Player p) {
        if (!hidden.remove(p.getUniqueId())) hidden.add(p.getUniqueId());
        AngelPlugin.msg(p, "Status bar " + (hidden.contains(p.getUniqueId()) ? "hidden" : "shown"));
    }

    /** Filled = energy, red = missing energy. Uses the pack's icons when it is on. */
    private Component energy(int energy) {
        boolean pack = plugin.pack();
        String full = pack ? "\uE001" : "\u25C6", empty = pack ? "\uE002" : "\u25C7", lost = pack ? "\uE003" : "\u25C6";
        String text = energy >= 0 ? full.repeat(energy) + empty.repeat(3 - energy) : lost.repeat(-energy);
        if (pack) return Component.text(text, NamedTextColor.WHITE).font(Key.key("angels", "hud"));
        return Component.text(text, energy >= 0 ? NamedTextColor.YELLOW : NamedTextColor.RED);
    }

    private void show(Player p) {
        if (hidden.contains(p.getUniqueId())) return;
        AngelPlugin.Data d = plugin.data(p);
        Component bar = Component.text(d.type.title, TextColor.color(d.type.color.asRGB()));
        if (plugin.fallen(p)) {
            p.sendActionBar(Component.text("Fallen Angel", NamedTextColor.DARK_GRAY));
            return;
        }
        if (!d.type.mythic()) {
            bar = bar.append(Component.text("  ")).append(energy(d.energy));
        }
        for (int slot = 1; slot <= 2; slot++) {
            String key = d.type == Type.ARCHANGEL ? "arch" + slot
                    : d.type == Type.DEMIGOD ? "god" + d.god + "_" + slot
                    : d.type.name() + slot;
            boolean locked = !d.type.mythic() && (d.energy < 2 || (slot == 2 && !d.upgraded));
            long left = plugin.angels.secondsLeft(p, key);
            bar = bar.append(Component.text("  [" + slot + "] " + (locked ? "Locked" : left > 0 ? left + "s" : "Ready"),
                    locked ? NamedTextColor.GRAY : left > 0 ? NamedTextColor.RED : NamedTextColor.GREEN));
        }
        p.sendActionBar(bar);
    }

    public void open(Player p) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, 9, Component.text("Choose your angel"));
        add(menu, 0, Material.BLUE_ICE, Type.FROST, "Passive: freezing hits, snow speed", "1: Cocytus's Judgment", "2: Ice Shards");
        add(menu, 1, Material.FEATHER, Type.WIND, "Passive: speed, no fall damage", "1: Heavenly Rush", "2: Divine Vortex");
        add(menu, 2, Material.OBSIDIAN, Type.GRAVITY, "Passive: Haste II, fall shockwave", "1: Gravitational Pull", "2: Gravity Manipulation");
        add(menu, 3, Material.WATER_BUCKET, Type.WATER, "Passive: water breathing, conduit", "1: Flood of Judgment", "2: Wrath of the Seas");
        add(menu, 4, Material.GOLDEN_APPLE, Type.LIFE, "Passive: extra hearts, better food", "1: Heart Harvest", "2: Sacred Detection");
        add(menu, 5, Material.BLAZE_POWDER, Type.FIRE, "Passive: fire resistance, auto smelt", "1: Solar Flame", "2: Celestial Flare");
        add(menu, 6, Material.OAK_SAPLING, Type.FOREST, "Passive: mobs ignore you", "1: Root Snare", "2: Nature's Echo");
        add(menu, 7, Material.NETHER_STAR, Type.DEMIGOD, "Mythic: four god powers", "Right-click relic to switch");
        add(menu, 8, Material.BOW, Type.ARCHANGEL, "Mythic: Holy Bow", "1: Divine Protection", "2: Divine Light");
        p.openInventory(menu.inventory);
    }

    private void add(Menu menu, int slot, Material icon, Type type, String... lines) {
        ItemStack item = new ItemStack(icon);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(type.title, TextColor.color(type.color.asRGB())).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        for (String line : lines) lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Click to choose", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        if (plugin.pack()) meta.setItemModel(new NamespacedKey("angels", "icon_" + type.name().toLowerCase(Locale.ROOT)));
        item.setItemMeta(meta);
        menu.inventory.setItem(slot, item);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu)) return;
        e.setCancelled(true);
        // menu slots are in the same order as the Type list
        int slot = e.getRawSlot();
        if (!(e.getWhoClicked() instanceof Player p) || !p.hasPermission("angels.admin") || slot < 0 || slot >= Type.values().length) return;
        Type type = Type.values()[slot];
        plugin.data(p).type = type;
        if (type == Type.DEMIGOD) AngelPlugin.give(p, plugin.items.relic());
        if (type == Type.ARCHANGEL) AngelPlugin.give(p, plugin.items.holyBow());
        plugin.save();
        plugin.later(1, p::closeInventory);
        AngelPlugin.msg(p, "You are now: " + type.title);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}
