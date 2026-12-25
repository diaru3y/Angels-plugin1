package me.angels;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** DemiGod, Arch Angel, Holy Bow and Corrupted Blade. */
public class Mythics implements Listener {
    private static final String[] GODS = {"Lightning", "Ice", "Psychic", "Strength"};
    private static final int[][] GOD_CD = {{120, 150}, {120, 90}, {150, 240}, {60, 120}};

    private final AngelPlugin plugin;
    private final Map<UUID, Long> switched = new HashMap<>(), protect = new HashMap<>(), charged = new HashMap<>(), rapid = new HashMap<>();
    private final Map<UUID, List<ItemDisplay>> cubes = new HashMap<>();
    private final Map<UUID, Integer> bowHits = new HashMap<>(), homing = new HashMap<>();
    private final Set<UUID> beamMode = new HashSet<>(), loaded = new HashSet<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final NamespacedKey holyArrow, homingArrow;

    public Mythics(AngelPlugin plugin) {
        this.plugin = plugin;
        holyArrow = new NamespacedKey(plugin, "holy");
        homingArrow = new NamespacedKey(plugin, "homing");
    }

    private static long now() { return Angels.now(); }

    // Sneak + offhand key = ability 1, offhand key = ability 2
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        boolean blade = plugin.items.is(p.getInventory().getItemInMainHand(), "blade");
        if (!blade && !plugin.data(p).type.mythic()) return;
        e.setCancelled(true);
        int slot = p.isSneaking() ? 1 : 2;
        if (blade) blade(p, slot); else ability(p, slot);
    }

    public void ability(Player p, int slot) {
        AngelPlugin.Data d = plugin.data(p);
        if (d.type == Type.ARCHANGEL) {
            plugin.angels.cast(p, "arch" + slot, slot, slot == 1 ? d.type.cd1 : d.type.cd2, () -> {
                // The bow has its own two powers while you hold it
                if (plugin.items.is(p.getInventory().getItemInMainHand(), "holybow")) {
                    if (slot == 1) { charged.put(p.getUniqueId(), now() + 30_000); AngelPlugin.msg(p, "Draw the Holy Bow to 100% and release."); }
                    else { rapid.put(p.getUniqueId(), now() + 30_000); AngelPlugin.msg(p, "Rapid fire for 30s!"); }
                } else if (slot == 1) protection(p); else divineLight(p);
                return true;
            });
        } else if (d.type == Type.DEMIGOD) {
            plugin.angels.cast(p, "god" + d.god + "_" + slot, slot, GOD_CD[d.god][slot - 1], () -> {
                switch (d.god * 10 + slot) {
                    case 1 -> storm(p);
                    case 2 -> tornado(p);
                    case 11 -> iceCubes(p);
                    case 12 -> Fx.targets(plugin, p, p.getLocation(), 20, true).forEach(t -> { plugin.angels.freeze(t, 5); Fx.effect(t, PotionEffectType.GLOWING, 100, 1); });
                    case 21 -> hypnosis(p);
                    case 22 -> repair(p, 50);
                    case 31 -> Fx.effect(p, PotionEffectType.STRENGTH, 120, 3);
                    case 32 -> { plugin.angels.chargeAttack(p); AngelPlugin.msg(p, "Your next hit does double damage (15s)."); }
                    default -> { return false; }
                }
                return true;
            });
        }
    }

    private static void repair(Player p, int amount) {
        for (ItemStack i : p.getInventory().getArmorContents()) {
            if (i != null && i.getItemMeta() instanceof Damageable m && m.getDamage() > 0) {
                m.setDamage(Math.max(0, m.getDamage() - amount));
                i.setItemMeta(m);
            }
        }
        Fx.sound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1.4f);
    }

    // ---- DemiGod ----
    private void storm(Player p) {
        var rng = ThreadLocalRandom.current();
        plugin.repeat(10, 20, i -> {
            if (!p.isOnline() || p.isDead()) return false;
            Location c = p.getLocation();
            Fx.spawn(c.clone().add(0, 6, 0), Particle.LARGE_SMOKE, 80, 4);
            p.getWorld().strikeLightningEffect(c.clone().add(rng.nextDouble(-10, 10), 0, rng.nextDouble(-10, 10)));
            var near = Fx.targets(plugin, p, c, 10, false);
            if (!near.isEmpty()) {
                LivingEntity t = near.get(rng.nextInt(near.size()));
                t.getWorld().strikeLightningEffect(t.getLocation());
                Fx.hurt(p, t, 1);
            }
            return true;
        }, null);
    }

    private void tornado(Player p) {
        List<LivingEntity> hit = Fx.targets(plugin, p, p.getLocation(), 20, true);
        plugin.repeat(2, 50, i -> {
            Location c = p.getLocation();
            for (double y = 0; y < 10; y += .4) {
                double a = i * .6 + y * 1.5, r = 2 + y * .6;
                Fx.dust(c.clone().add(Math.cos(a) * r, y, Math.sin(a) * r), Color.GRAY, 2f, 2, .2);
            }
            int n = 0;
            for (LivingEntity e : hit) {
                if (e.isDead() || !e.getWorld().equals(c.getWorld())) continue;
                double a = i * .25 + n++ * 1.3;
                Vector to = c.clone().add(Math.cos(a) * 5, 2.5, Math.sin(a) * 5).toVector().subtract(e.getLocation().toVector());
                e.setVelocity(to.multiply(.2));
                e.setFallDistance(0);
                if (i % 10 == 9) Fx.hurt(p, e, 2);
            }
            return true;
        }, null);
    }

    private void iceCubes(Player p) {
        List<ItemDisplay> list = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            list.add(p.getWorld().spawn(p.getLocation().add(0, 2.8, 0), ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(Material.ICE));
                d.setPersistent(false);
                d.setBillboard(Display.Billboard.CENTER);
                d.setTeleportDuration(2);
            }));
        }
        cubes.put(p.getUniqueId(), list);
        AngelPlugin.msg(p, "Right-click with the relic to throw each ice cube (20s).");
        plugin.repeat(2, 200, i -> {
            if (cubes.get(p.getUniqueId()) != list || list.isEmpty() || !p.isOnline() || p.isDead()) return false;
            for (int k = 0; k < list.size(); k++) {
                Location at = p.getLocation().add(new Vector(1, 2.6, 0).rotateAroundY(k * Math.PI * 2 / 5 + i * .1));
                at.setYaw(0); at.setPitch(0);
                list.get(k).teleport(at);
            }
            return true;
        }, () -> { list.forEach(Entity::remove); cubes.remove(p.getUniqueId(), list); });
    }

    private void hypnosis(Player p) {
        for (LivingEntity t : Fx.targets(plugin, p, p.getLocation(), 15, false)) {
            Fx.effect(t, PotionEffectType.BLINDNESS, 120, 1);
            Fx.hurt(p, t, 2);
            plugin.repeat(2, 40, i -> {
                Location eye = t.getEyeLocation();
                Vector f = eye.getDirection(), right = f.clone().crossProduct(new Vector(0, 1, 0));
                if (right.lengthSquared() < .01) right = new Vector(1, 0, 0);
                right.normalize();
                Vector up = right.clone().crossProduct(f).normalize();
                Location c = eye.clone().add(f.clone().multiply(3));
                for (double a = 0; a < Math.PI * 6; a += .3) {
                    double r = a * .12, x = a + i * .5;
                    Fx.dust(c.clone().add(right.clone().multiply(Math.cos(x) * r)).add(up.clone().multiply(Math.sin(x) * r)), Color.PURPLE, 1f, 1, 0);
                }
                return !t.isDead();
            }, null);
        }
    }

    @EventHandler
    public void onClick(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getHand() != EquipmentSlot.HAND) return;
        ItemStack item = e.getItem();
        if (e.getAction().isRightClick() && plugin.items.is(item, "relic")) {
            e.setCancelled(true);
            AngelPlugin.Data d = plugin.data(p);
            if (d.type != Type.DEMIGOD) return;
            List<ItemDisplay> list = cubes.get(p.getUniqueId());
            if (list != null && !list.isEmpty()) {
                list.remove(list.size() - 1).remove();
                plugin.angels.projectile(p, p.getEyeLocation(), p.getEyeLocation().getDirection(), Color.fromRGB(150, 220, 255), 1, true);
                return;
            }
            long left = switched.getOrDefault(p.getUniqueId(), 0L) - now();
            if (left > 0) { AngelPlugin.subtitle(p, "Switch ready in " + (left / 1000 + 1) + "s", NamedTextColor.RED); return; }
            d.god = (d.god + 1) % GODS.length;
            switched.put(p.getUniqueId(), now() + 180_000);
            AngelPlugin.msg(p, "God power: " + GODS[d.god]);
        }
        if (e.getAction().isLeftClick() && plugin.items.is(item, "holybow") && plugin.passive(p, Type.ARCHANGEL)) {
            boolean on = beamMode.add(p.getUniqueId());
            if (!on) beamMode.remove(p.getUniqueId());
            AngelPlugin.subtitle(p, on ? "Warden beam mode" : "Normal bow", NamedTextColor.AQUA);
        }
        if (e.getAction().isRightClick() && plugin.items.is(item, "holybow") && plugin.data(p).type == Type.ARCHANGEL
                && charged.getOrDefault(p.getUniqueId(), 0L) > now() && !bars.containsKey(p.getUniqueId())) chargeBar(p);
        if (e.getAction().isRightClick() && plugin.items.is(item, "blade") && p.isSneaking()) blade(p, 3);
    }

    // ---- Arch Angel ----
    private void protection(Player p) {
        protect.put(p.getUniqueId(), now() + 7500);
        Fx.sound(p.getLocation(), Sound.ITEM_TOTEM_USE, 1.4f);
        plugin.repeat(3, 50, i -> {
            Location l = p.getLocation().add(0, 1, 0);
            Fx.dust(l, Color.YELLOW, 1.4f, 10, .7);
            Fx.dust(l, Color.WHITE, 1.4f, 10, .7);
            Fx.spawn(l, Particle.ENCHANT, 25, .8);
            return !p.isDead();
        }, null);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onProtected(EntityDamageEvent e) {
        if (protect.getOrDefault(e.getEntity().getUniqueId(), 0L) > now() && e.getCause() != EntityDamageEvent.DamageCause.KILL) e.setCancelled(true);
    }

    private void divineLight(Player p) {
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 2);
        for (Player t : p.getWorld().getPlayers()) {
            if (t.equals(p) || t.getLocation().distanceSquared(p.getLocation()) > 400) continue;
            Fx.effect(t, PotionEffectType.BLINDNESS, 100, 1);
            Fx.dust(t.getEyeLocation().add(t.getEyeLocation().getDirection()), Color.WHITE, 4f, 60, .4);
            Fx.dust(t.getLocation().add(0, 1, 0), Color.YELLOW, 1.5f, 40, .8);
            if (!plugin.trusts(p, t)) Fx.hurt(p, t, 3);
        }
    }

    // ---- Holy Bow ----
    private void chargeBar(Player p) {
        BossBar bar = BossBar.bossBar(Component.text("Holy charge 0%"), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        bars.put(p.getUniqueId(), bar);
        p.showBossBar(bar);
        plugin.repeat(2, 600, i -> {
            if (bars.get(p.getUniqueId()) != bar || !p.isOnline() || !plugin.items.is(p.getInventory().getItemInMainHand(), "holybow")) return false;
            if (i > 3 && !p.isHandRaised()) return false;
            float f = Math.min(1f, i / 50f);
            bar.progress(f);
            bar.name(Component.text("Holy charge " + (int) (f * 100) + "%"));
            if (f >= 1) loaded.add(p.getUniqueId());
            return true;
        }, () -> {
            // wait one tick so a release at 100% is still seen by the shoot event
            plugin.later(1, () -> { p.hideBossBar(bar); bars.remove(p.getUniqueId(), bar); loaded.remove(p.getUniqueId()); });
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !plugin.items.is(e.getBow(), "holybow")) return;
        if (!plugin.passive(p, Type.ARCHANGEL)) return;
        UUID id = p.getUniqueId();
        if (loaded.remove(id)) {
            charged.remove(id);
            e.setCancelled(true);
            Fx.beam(plugin, p, 6, 40);
            return;
        }
        if (rapid.getOrDefault(id, 0L) > now()) {
            e.setCancelled(true);
            p.setCooldown(Material.BOW, 100);
            plugin.repeat(1, 10, i -> {
                Arrow a = p.launchProjectile(Arrow.class, p.getEyeLocation().getDirection().multiply(3));
                mark(p, a);
                a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                return true;
            }, null);
            return;
        }
        if (beamMode.contains(id) && e.getForce() >= .95f) {
            e.setCancelled(true);
            p.setCooldown(Material.BOW, 80);
            Fx.beam(plugin, p, 3, 30);
            return;
        }
        if (e.getProjectile() instanceof AbstractArrow a) mark(p, a);
    }

    private void mark(Player p, AbstractArrow a) {
        a.getPersistentDataContainer().set(holyArrow, PersistentDataType.BYTE, (byte) 1);
        int left = homing.getOrDefault(p.getUniqueId(), 0);
        if (left <= 0) return;
        homing.put(p.getUniqueId(), left - 1);
        a.getPersistentDataContainer().set(homingArrow, PersistentDataType.BYTE, (byte) 1);
        plugin.repeat(1, 100, i -> {
            if (a.isDead() || a.isInBlock()) return false;
            Fx.dust(a.getLocation(), Color.YELLOW, 1f, 2, 0);
            Fx.targets(plugin, p, a.getLocation(), 20, true).stream()
                    .min(Comparator.comparingDouble(t -> t.getLocation().distanceSquared(a.getLocation())))
                    .ifPresent(t -> a.setVelocity(t.getEyeLocation().toVector().subtract(a.getLocation().toVector()).normalize().multiply(2)));
            return true;
        }, null);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onArrowHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof AbstractArrow a) || !(a.getShooter() instanceof Player p) || !(e.getEntity() instanceof LivingEntity t)) return;
        var tags = a.getPersistentDataContainer();
        if (!tags.has(holyArrow)) return;
        if (tags.has(homingArrow)) {
            Fx.effect(t, PotionEffectType.GLOWING, 800, 1);
            PotionEffectType[] bad = {PotionEffectType.POISON, PotionEffectType.SLOWNESS, PotionEffectType.WEAKNESS, PotionEffectType.WITHER, PotionEffectType.MINING_FATIGUE};
            Fx.effect(t, bad[ThreadLocalRandom.current().nextInt(bad.length)], 200, 1);
        } else if (bowHits.merge(p.getUniqueId(), 1, Integer::sum) >= 10) {
            bowHits.put(p.getUniqueId(), 0);
            homing.put(p.getUniqueId(), 10);
            AngelPlugin.msg(p, "Aimbot: your next 10 arrows home in!");
        }
    }

    // ---- Corrupted Blade ----
    void blade(Player p, int slot) {
        plugin.angels.cast(p, "blade" + slot, slot == 3 ? 1 : slot, 90, () -> {
            if (slot == 3) { dashes(p); return true; }
            Entity looked = p.getTargetEntity(20);
            if (!(looked instanceof LivingEntity t) || (t instanceof Player tp && plugin.trusts(p, tp))) {
                AngelPlugin.msg(p, "Look at an enemy.");
                return false;
            }
            if (slot == 1) {
                Fx.effect(t, PotionEffectType.BLINDNESS, 460, 1);
                Fx.effect(t, PotionEffectType.NAUSEA, 460, 4);
                plugin.repeat(5, 92, i -> {
                    Location l = t.getLocation().add(0, 1, 0);
                    for (Color c : new Color[]{Color.BLACK, Color.RED, Color.YELLOW}) Fx.dust(l, c, 1.5f, 6, .7);
                    return !t.isDead();
                }, null);
            } else {
                plugin.angels.root(t, 9);
                plugin.repeat(8, 2, i -> {
                    Fx.spawn(t.getLocation().add(0, 1, 0), Particle.SWEEP_ATTACK, 5, .6);
                    Fx.sound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, .7f);
                    Fx.hurt(p, t, 1.5);
                    return true;
                }, null);
            }
            return true;
        });
    }

    private void dashes(Player p) {
        plugin.repeat(15, 3, n -> {
            if (!p.isOnline() || p.isDead()) return false;
            Vector dir = p.getEyeLocation().getDirection().normalize();
            Set<LivingEntity> done = new HashSet<>();
            plugin.repeat(1, 6, i -> {
                p.setVelocity(dir.clone().multiply(1.4));
                p.setFallDistance(0);
                Fx.dust(p.getLocation().add(0, 1, 0), Color.ORANGE, 2f, 20, .3);
                for (LivingEntity t : Fx.targets(plugin, p, p.getLocation(), 2.5, true)) if (done.add(t)) Fx.hurt(p, t, 2.5);
                return true;
            }, () -> p.setVelocity(dir.clone().multiply(.2)));
            return true;
        }, null);
    }

    public void cleanup() {
        cubes.values().forEach(l -> l.forEach(Entity::remove));
        bars.forEach((id, bar) -> { Player p = Bukkit.getPlayer(id); if (p != null) p.hideBossBar(bar); });
    }
}
