package me.angels;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Divine energy, upgrader, rebirth, wardens and the 3-mace limit. */
public class Rules implements Listener {
    private final AngelPlugin plugin;
    private final NamespacedKey plainMace, warden;

    public Rules(AngelPlugin plugin) {
        this.plugin = plugin;
        plainMace = new NamespacedKey(plugin, "plainmace");
        warden = new NamespacedKey(plugin, "buffed");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        AngelPlugin.Data d = plugin.data(p);
        AngelPlugin.msg(p, "You are a " + d.type.title + " (Divine Energy " + d.energy + ")");
        plugin.commands.help(p);
        plugin.save();
    }

    @EventHandler
    public void onKill(PlayerDeathEvent e) {
        Player victim = e.getEntity(), killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;
        AngelPlugin.Data v = plugin.data(victim), k = plugin.data(killer);
        if (v.energy <= -3) return; // nothing left to steal
        v.energy--;
        if (k.energy < 3 && !plugin.fallen(killer)) k.energy++;
        AngelPlugin.msg(killer, "Divine Energy: " + k.energy);
        AngelPlugin.msg(victim, v.energy <= -3 ? "You are now a FALLEN ANGEL." : "Divine Energy: " + v.energy);
        plugin.save();
    }

    @EventHandler
    public void onUseItem(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick() || e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack i = e.getItem();
        String id = plugin.items.idOf(i);
        if (!"upgrader".equals(id) && !"rebirth".equals(id)) return;
        e.setCancelled(true);
        if (plugin.angels.isFrozen(p)) return;
        AngelPlugin.Data d = plugin.data(p);
        if (id.equals("upgrader")) {
            if (d.upgraded || d.type.mythic() || plugin.fallen(p)) { AngelPlugin.msg(p, "You can't use this right now."); return; }
            d.upgraded = true;
            i.setAmount(i.getAmount() - 1);
            Fx.sound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1);
            Fx.spawn(p.getLocation().add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 150, .8);
            AngelPlugin.msg(p, "Divine Blessing used: ability 2 and four wings unlocked.");
        } else {
            i.setAmount(i.getAmount() - 1);
            rebirth(p, d);
        }
        plugin.save();
    }

    private void rebirth(Player p, AngelPlugin.Data d) {
        Type old = d.type, next = plugin.randomBase(old);
        d.type = next;
        if (d.energy <= -3) d.energy = 0;
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, .7f);
        plugin.repeat(1, 80, t -> {
            Location l = p.getLocation();
            double r = 2.5 * (1 - t / 100.0), y = t / 30.0;
            for (int k = 0; k < 4; k++) {
                double a = t * .3 + k * Math.PI / 2;
                Fx.dust(l.clone().add(Math.cos(a) * r, y, Math.sin(a) * r), t < 40 ? old.color : next.color, 1.8f, 4, .05);
                Fx.spawn(l.clone().add(Math.cos(-a) * r, 2.7 - y, Math.sin(-a) * r), Particle.END_ROD, 1, 0);
            }
            Fx.spawn(l.clone().add(0, 1, 0), Particle.ENCHANT, 20, 1.5);
            if (t % 10 == 0) Fx.sound(l, Sound.BLOCK_AMETHYST_BLOCK_CHIME, .5f + t / 60f);
            return p.isOnline();
        }, () -> {
            Location c = p.getLocation().add(0, 1, 0);
            Fx.spawn(c, Particle.TOTEM_OF_UNDYING, 300, 1.2);
            Fx.spawn(c, Particle.EXPLOSION, 5, 1);
            Fx.dust(c, next.color, 3f, 200, 1.5);
            Fx.sound(c, Sound.ITEM_TOTEM_USE, 1);
            AngelPlugin.msg(p, "Reborn as a " + next.title + "!");
        });
    }

    // ---- custom items can't be used up in vanilla recipes ----
    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        for (ItemStack i : e.getInventory().getMatrix()) {
            if (plugin.items.idOf(i) != null) { e.getInventory().setResult(null); return; }
        }
    }

    // ---- wardens: buffed, drop hearts ----
    @EventHandler
    public void onSpawn(CreatureSpawnEvent e) {
        if (!(e.getEntity() instanceof Warden w) || w.getPersistentDataContainer().has(warden)) return;
        w.getPersistentDataContainer().set(warden, PersistentDataType.BYTE, (byte) 1);
        var max = w.getAttribute(Attribute.MAX_HEALTH);
        max.setBaseValue(Math.min(1024, max.getBaseValue() * 1.5));
        w.setHealth(max.getValue());
    }

    @EventHandler
    public void onWardenDeath(EntityDeathEvent e) {
        if (e.getEntity() instanceof Warden && e.getEntity().getKiller() != null) e.getDrops().add(plugin.items.wardenHeart());
    }

    // ---- maces: 3 in total, only the first can be enchanted ----
    private int maces() { return plugin.getConfig().getInt("maces-crafted"); }

    private ItemStack registerMace(ItemStack result, String crafter) {
        int number = maces() + 1;
        plugin.getConfig().set("maces-crafted", number);
        plugin.saveConfig();
        if (number == 1) {
            Bukkit.broadcast(Component.text("The Mace Has Been Crafted By " + crafter, NamedTextColor.GOLD));
            return result;
        }
        ItemStack copy = result.clone();
        ItemMeta m = copy.getItemMeta();
        m.getPersistentDataContainer().set(plainMace, PersistentDataType.BYTE, (byte) 1);
        copy.setItemMeta(m);
        return copy;
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGHEST)
    public void onCraft(CraftItemEvent e) {
        ItemStack r = e.getInventory().getResult();
        if (r == null || r.getType() != Material.MACE) return;
        Player p = (Player) e.getWhoClicked();
        // one plain click onto an empty cursor, so every craft is counted exactly once
        boolean plain = (e.getClick() == ClickType.LEFT || e.getClick() == ClickType.RIGHT) && e.getCursor().getType().isAir();
        if (maces() >= 3 || !plain) {
            e.setCancelled(true);
            AngelPlugin.msg(p, maces() >= 3 ? "All 3 maces already exist." : "Craft the mace with a normal click and an empty cursor.");
            return;
        }
        e.setCurrentItem(registerMace(r, p.getName()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) { if (e.getResult().getType() == Material.MACE) e.setCancelled(true); }

    private boolean locked(ItemStack i) {
        return i != null && i.hasItemMeta() && i.getItemMeta().getPersistentDataContainer().has(plainMace);
    }

    @EventHandler
    public void onAnvil(PrepareAnvilEvent e) {
        if (locked(e.getInventory().getItem(0)) || locked(e.getInventory().getItem(1))) e.setResult(null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) { if (locked(e.getItem())) e.setCancelled(true); }
}
