package me.angels;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class Passives implements Listener {
    private final AngelPlugin plugin;
    private final NamespacedKey healthKey, autoKey;
    private final Map<UUID, int[]> combo = new HashMap<>();
    private final Map<UUID, Long> lastHit = new HashMap<>();
    private final Set<UUID> extending = new HashSet<>();
    private int harvested;
    private static final Set<PotionEffectType> GOOD = Set.of(PotionEffectType.SPEED, PotionEffectType.HASTE, PotionEffectType.STRENGTH,
            PotionEffectType.JUMP_BOOST, PotionEffectType.REGENERATION, PotionEffectType.RESISTANCE, PotionEffectType.FIRE_RESISTANCE,
            PotionEffectType.WATER_BREATHING, PotionEffectType.INVISIBILITY, PotionEffectType.NIGHT_VISION, PotionEffectType.SLOW_FALLING);

    public Passives(AngelPlugin plugin) {
        this.plugin = plugin;
        healthKey = new NamespacedKey(plugin, "hearts");
        autoKey = new NamespacedKey(plugin, "auto");
        plugin.every(20, () -> Bukkit.getOnlinePlayers().forEach(this::refresh));
        plugin.every(5, () -> Bukkit.getOnlinePlayers().forEach(this::looks));
    }

    private boolean has(Player p, Type t) { return plugin.passive(p, t); }

    private void keep(Player p, PotionEffectType t, int level) {
        p.addPotionEffect(new PotionEffect(t, t.equals(PotionEffectType.CONDUIT_POWER) ? 300 : 60, level - 1, true, false, true));
    }

    private void refresh(Player p) {
        AngelPlugin.Data d = plugin.data(p);
        if (has(p, Type.FROST)) {
            Material under = p.getLocation().subtract(0, .2, 0).getBlock().getType();
            if (under.name().contains("SNOW") || under.name().contains("ICE")) keep(p, PotionEffectType.SPEED, 1);
        }
        if (has(p, Type.WIND)) keep(p, PotionEffectType.SPEED, 1);
        if (has(p, Type.GRAVITY)) keep(p, PotionEffectType.HASTE, 2);
        if (has(p, Type.WATER)) {
            keep(p, PotionEffectType.WATER_BREATHING, 1);
            keep(p, PotionEffectType.CONDUIT_POWER, 1);
            if (p.isInWater()) keep(p, PotionEffectType.SPEED, 2);
        }
        if (has(p, Type.LIFE)) keep(p, PotionEffectType.HERO_OF_THE_VILLAGE, 3);
        if (has(p, Type.FIRE)) keep(p, PotionEffectType.FIRE_RESISTANCE, 1);
        if (has(p, Type.FOREST)) keep(p, PotionEffectType.WEAVING, 1);
        if (has(p, Type.DEMIGOD)) keep(p, PotionEffectType.STRENGTH, 1);
        if (has(p, Type.ARCHANGEL)) keep(p, PotionEffectType.RESISTANCE, 1);

        // extra hearts
        double extra = 0;
        if (d.type == Type.DEMIGOD) extra = 10;
        else if (d.type == Type.LIFE) extra = d.energy >= 1 ? 2 * Math.min(3, d.energy) : 0;
        else if (!d.type.mythic() && d.energy >= 3) extra = 2;
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        var current = max.getModifier(healthKey);
        if (current == null ? extra != 0 : current.getAmount() != extra) {
            max.removeModifier(healthKey);
            if (extra != 0) max.addTransientModifier(new AttributeModifier(healthKey, extra, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
        }

        if (!plugin.getConfig().getBoolean("shield-blocking")) p.setCooldown(Material.SHIELD, 40);
        enchantSweep(p);
        if (has(p, Type.ARCHANGEL) && (p.getTicksLived() / 20) % 5 == 0) {
            for (ItemStack i : p.getInventory().getArmorContents()) {
                if (i != null && i.getItemMeta() instanceof Damageable m && m.getDamage() > 0) { m.setDamage(m.getDamage() - 1); i.setItemMeta(m); }
            }
        }
    }

    // ---- auto enchants: added while you qualify, removed again when you don't ----
    private Map<Enchantment, Integer> wanted(Player p, ItemStack i, boolean worn) {
        Map<Enchantment, Integer> m = new HashMap<>();
        String n = i.getType().name();
        boolean tool = i.getItemMeta() instanceof Damageable && i.getType().getMaxDurability() > 0;
        if (has(p, Type.WATER) && worn && n.endsWith("_BOOTS")) m.put(Enchantment.DEPTH_STRIDER, 3);
        if (has(p, Type.WATER) && worn && n.endsWith("_HELMET")) m.put(Enchantment.AQUA_AFFINITY, 1);
        if (has(p, Type.FIRE) && worn && n.endsWith("_BOOTS")) m.put(Enchantment.SOUL_SPEED, 3);
        if (has(p, Type.LIFE) && tool) m.put(Enchantment.UNBREAKING, 3);
        if (has(p, Type.FOREST)) {
            if (n.endsWith("_SWORD")) m.put(Enchantment.LOOTING, 3);
            if ((n.endsWith("_PICKAXE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE"))
                    && !i.containsEnchantment(Enchantment.SILK_TOUCH)) m.put(Enchantment.FORTUNE, 2);
        }
        if (has(p, Type.DEMIGOD) && (n.endsWith("_SWORD") || n.endsWith("_AXE"))) m.put(Enchantment.SHARPNESS, 5);
        if (has(p, Type.ARCHANGEL) && tool) m.put(Enchantment.MENDING, 1);
        return m;
    }

    private void enchantSweep(Player p) {
        PlayerInventory inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        for (int slot = 0; slot < all.length; slot++) {
            ItemStack i = all[slot];
            if (i == null || i.getType().isAir() || i.getType() == Material.MACE) continue;
            ItemMeta meta = i.getItemMeta();
            if (meta == null) continue;
            Map<Enchantment, Integer> want = wanted(p, i, slot >= 36 && slot <= 39);
            // marker format: "key:previousLevel;..."
            String marker = meta.getPersistentDataContainer().getOrDefault(autoKey, PersistentDataType.STRING, "");
            StringBuilder keep = new StringBuilder();
            boolean changed = false;
            for (String part : marker.split(";")) {
                if (part.isEmpty()) continue;
                String[] s = part.split("=");
                Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.fromString(s[0]));
                if (en == null) continue;
                if (want.containsKey(en)) { keep.append(part).append(';'); continue; }
                meta.removeEnchant(en);
                int before = Integer.parseInt(s[1]);
                if (before > 0) meta.addEnchant(en, before, true);
                changed = true;
            }
            for (var w : want.entrySet()) {
                int before = meta.getEnchantLevel(w.getKey());
                if (before >= w.getValue()) continue;
                meta.addEnchant(w.getKey(), w.getValue(), true);
                keep.append(w.getKey().getKey()).append('=').append(before).append(';');
                changed = true;
            }
            if (!changed) continue;
            if (keep.isEmpty()) meta.getPersistentDataContainer().remove(autoKey);
            else meta.getPersistentDataContainer().set(autoKey, PersistentDataType.STRING, keep.toString());
            i.setItemMeta(meta);
            inv.setItem(slot, i);
        }
    }

    // ---- powder snow, lava speed ----
    private void looks(Player p) {
        if (p.getGameMode() == GameMode.SPECTATOR || p.isInvisible()) return;
        if (has(p, Type.FROST) && !p.isSneaking()) {
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
                Block b = p.getLocation().add(x, -.6, z).getBlock();
                if (b.getType() == Material.POWDER_SNOW) p.sendBlockChange(b.getLocation(), Material.SNOW_BLOCK.createBlockData());
            }
        }
        if (has(p, Type.FIRE) && p.isInLava() && p.isSprinting()) p.setVelocity(p.getLocation().getDirection().multiply(.45));
    }

    // ---- damage rules ----
    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        var cause = e.getCause();
        if (cause == EntityDamageEvent.DamageCause.FREEZE && has(p, Type.FROST)) e.setCancelled(true);
        if (cause == EntityDamageEvent.DamageCause.FALL) {
            if (has(p, Type.GRAVITY) && p.getFallDistance() > 10) {
                Fx.ring(p.getLocation(), 3, Color.WHITE);
                Fx.ring(p.getLocation(), 5, Color.BLUE);
                Fx.sound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, .6f);
                Fx.targets(plugin, p, p.getLocation(), 5, true).forEach(t -> Fx.hurt(p, t, 1.5));
            }
            if (has(p, Type.WIND)) e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (Fx.abilityDamage) return;
        if (e.getDamager() instanceof Warden && e.getEntity() instanceof Player v && has(v, Type.FOREST)) e.setDamage(e.getDamage() * 1.5);
        else if (e.getDamager() instanceof Warden) e.setDamage(e.getDamage() * 1.25);
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity t)) return;
        var rng = ThreadLocalRandom.current();
        if (has(p, Type.FROST) && rng.nextInt(10) == 0) {
            t.setFreezeTicks(t.getMaxFreezeTicks() + 40);
            Fx.effect(t, PotionEffectType.SLOWNESS, 40, 1);
        }
        if (has(p, Type.DEMIGOD)) {
            long now = Angels.now();
            int[] c = combo.computeIfAbsent(p.getUniqueId(), k -> new int[2]);
            if (now - lastHit.getOrDefault(p.getUniqueId(), 0L) > 3000) c[0] = 0;
            lastHit.put(p.getUniqueId(), now);
            if (c[0] >= 3) { e.setDamage(e.getDamage() * 1.5); Fx.spawn(t.getLocation().add(0, 1, 0), Particle.CRIT, 25, .5); c[0] = 0; }
            else c[0]++;
            if (!(t instanceof Player)) e.setDamage(e.getDamage() * 2);
        }
        if (has(p, Type.ARCHANGEL) && combo.computeIfAbsent(p.getUniqueId(), k -> new int[2])[1]++ % 10 == 9) {
            PotionEffectType[] bad = {PotionEffectType.POISON, PotionEffectType.MINING_FATIGUE, PotionEffectType.WITHER};
            Fx.effect(t, bad[rng.nextInt(bad.length)], 40, 1);
        }
        if (!(t instanceof Player v) || plugin.trusts(p, v)) return;
        if (has(p, Type.FOREST) && combo.computeIfAbsent(p.getUniqueId(), k -> new int[2])[1]++ % 3 == 2) {
            for (var slot : new org.bukkit.inventory.EquipmentSlot[]{org.bukkit.inventory.EquipmentSlot.HEAD, org.bukkit.inventory.EquipmentSlot.CHEST,
                    org.bukkit.inventory.EquipmentSlot.LEGS, org.bukkit.inventory.EquipmentSlot.FEET}) {
                ItemStack worn = v.getInventory().getItem(slot);
                if (worn != null && worn.getType().getMaxDurability() > 0) v.damageItemStack(slot, 4);
            }
        }
        if (e.isCritical() && plugin.angels.harvesting(p)) {
            // +1 heart for 5 seconds
            var max = p.getAttribute(Attribute.MAX_HEALTH);
            NamespacedKey key = new NamespacedKey(plugin, "harvest" + harvested++);
            max.addTransientModifier(new AttributeModifier(key, 2, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
            p.heal(2);
            plugin.later(100, () -> max.removeModifier(key));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && has(p, Type.FOREST) && e.getEntity() instanceof Monster && !(e.getEntity() instanceof Warden)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShriek(BlockReceiveGameEvent e) {
        if (e.getBlock().getType() == Material.SCULK_SHRIEKER && e.getEntity() instanceof Player p && has(p, Type.WIND)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onWindCharge(ProjectileLaunchEvent e) {
        if (e.getEntity().getType() == EntityType.WIND_CHARGE && e.getEntity().getShooter() instanceof Player p
                && has(p, Type.WIND) && p.getGameMode() != GameMode.CREATIVE && ThreadLocalRandom.current().nextBoolean()) {
            plugin.later(1, () -> AngelPlugin.give(p, new ItemStack(Material.WIND_CHARGE)));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBow(EntityShootBowEvent e) {
        if (e.getEntity() instanceof Player p && has(p, Type.FIRE)) e.getProjectile().setFireTicks(200);
    }

    // ---- potions / food ----
    @EventHandler(ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p) || e.getNewEffect() == null) return;
        PotionEffect n = e.getNewEffect();
        if (n.getType().equals(PotionEffectType.WITHER) && has(p, Type.LIFE)) e.setCancelled(true);
        var cause = e.getCause();
        boolean potion = cause == EntityPotionEffectEvent.Cause.POTION_DRINK || cause == EntityPotionEffectEvent.Cause.POTION_SPLASH;
        if (potion && has(p, Type.ARCHANGEL) && GOOD.contains(n.getType()) && extending.add(p.getUniqueId())) {
            plugin.later(1, () -> {
                p.addPotionEffect(n.withDuration(n.getDuration() + 3600));
                extending.remove(p.getUniqueId());
            });
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        if (plugin.angels.isFrozen(p) && e.getItem().getType() != Material.GOLDEN_APPLE && e.getItem().getType() != Material.ENCHANTED_GOLDEN_APPLE) {
            e.setCancelled(true);
            return;
        }
        if (!has(p, Type.LIFE)) return;
        Material m = e.getItem().getType();
        plugin.later(1, () -> {
            if (m == Material.GOLDEN_CARROT) {
                Fx.effect(p, PotionEffectType.REGENERATION, 100, 2);
                Fx.effect(p, PotionEffectType.ABSORPTION, 2400, 1);
                p.setCooldown(Material.GOLDEN_CARROT, 200);
            } else if (m == Material.GOLDEN_APPLE) Fx.effect(p, PotionEffectType.ABSORPTION, 2400, 2);
            else if (m == Material.ENCHANTED_GOLDEN_APPLE) Fx.effect(p, PotionEffectType.ABSORPTION, 2400, 5);
        });
    }

    @EventHandler
    public void onMend(PlayerItemMendEvent e) {
        if (has(e.getPlayer(), Type.ARCHANGEL)) e.setRepairAmount(e.getRepairAmount() * 2);
    }

    @EventHandler
    public void onBottle(ExpBottleEvent e) {
        if (e.getEntity().getShooter() instanceof Player p && has(p, Type.FOREST)) e.setExperience(e.getExperience() * 2);
    }

    // ---- mining ----
    private String pos(Block b) { return b.getX() + "," + b.getY() + "," + b.getZ(); }

    /** Player-placed ancient debris is remembered so it can't be duplicated. */
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (e.getBlock().getType() == Material.ANCIENT_DEBRIS)
            e.getBlock().getChunk().getPersistentDataContainer().set(new NamespacedKey(plugin, "p" + pos(e.getBlock()).replace(',', '.')), PersistentDataType.BYTE, (byte) 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        Material block = e.getBlockState().getType();
        NamespacedKey placed = new NamespacedKey(plugin, "p" + pos(e.getBlock()).replace(',', '.'));
        var chunk = e.getBlock().getChunk().getPersistentDataContainer();
        boolean wasPlaced = chunk.has(placed);
        chunk.remove(placed);
        for (Item item : e.getItems()) {
            ItemStack s = item.getItemStack();
            if (block == Material.ANCIENT_DEBRIS && !wasPlaced && has(p, Type.FOREST)) s.setAmount(s.getAmount() * 2);
            if (has(p, Type.FIRE)) {
                Material out = switch (s.getType()) {
                    case RAW_IRON -> Material.IRON_INGOT;
                    case RAW_GOLD -> Material.GOLD_INGOT;
                    case RAW_COPPER -> Material.COPPER_INGOT;
                    case ANCIENT_DEBRIS -> Material.NETHERITE_SCRAP;
                    default -> null;
                };
                if (out != null) s = new ItemStack(out, s.getAmount());
            }
            item.setItemStack(s);
        }
    }
}
