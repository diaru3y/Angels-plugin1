package me.angels;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/** Abilities of the 7 base angels, cooldowns, freeze/root, gravity blocks. */
public class Angels implements Listener {
    private final AngelPlugin plugin;
    private final Map<UUID, Long> global = new HashMap<>(), usedFirst = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> frozen = new HashMap<>(), rooted = new HashMap<>(), harvest = new HashMap<>(), burning = new HashMap<>();
    private final Map<UUID, Long> echo = new HashMap<>(); // charge start time
    private final Map<UUID, Double> echoPower = new HashMap<>();
    private final Map<UUID, Long> chargeHit = new HashMap<>();
    private final Map<UUID, Grab> grabs = new HashMap<>();

    private static class Grab { int left = 3; long until; BlockDisplay held; org.bukkit.block.data.BlockData data; }

    public Angels(AngelPlugin plugin) { this.plugin = plugin; }

    static long now() { return System.currentTimeMillis(); }

    private static boolean active(Map<UUID, Long> map, Entity e) { return map.getOrDefault(e.getUniqueId(), 0L) > now(); }

    public boolean isFrozen(Entity e) { return active(frozen, e); }
    public boolean harvesting(Player p) { return active(harvest, p); }

    public void chargeAttack(Player p) { chargeHit.put(p.getUniqueId(), now() + 15_000); }

    /** DemiGod charge attack: doubles the next melee hit. */
    @EventHandler(ignoreCancelled = true)
    public void onChargedHit(EntityDamageByEntityEvent e) {
        if (Fx.abilityDamage || !(e.getDamager() instanceof Player p) || !active(chargeHit, p)) return;
        chargeHit.remove(p.getUniqueId());
        e.setDamage(e.getDamage() * 2);
    }

    public void freeze(LivingEntity e, int seconds) {
        frozen.put(e.getUniqueId(), now() + seconds * 1000L);
        e.setVelocity(new Vector());
        plugin.repeat(10, seconds * 2, i -> {
            if (e.isDead()) return false;
            e.setFreezeTicks(e.getMaxFreezeTicks());
            Fx.spawn(e.getLocation().add(0, 1, 0), Particle.SNOWFLAKE, 12, 0.5);
            return true;
        }, null);
        if (e instanceof Mob m && m.isAware()) { m.setAware(false); plugin.later(seconds * 20, () -> m.setAware(true)); }
    }

    public void root(LivingEntity e, int seconds) {
        rooted.put(e.getUniqueId(), now() + seconds * 1000L);
        if (e instanceof Mob m && m.isAware()) { m.setAware(false); plugin.later(seconds * 20, () -> m.setAware(true)); }
    }

    /** Shared gate: global 4s cooldown, 5s delay between ability 1 and 2, then the ability's own cooldown. */
    public void cast(Player p, String key, int slot, int seconds, java.util.function.BooleanSupplier body) {
        if (isFrozen(p) || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) return;
        UUID id = p.getUniqueId();
        long own = cooldowns.getOrDefault(id + key, 0L) - now();
        if (!testers.contains(id) && (global.getOrDefault(id, 0L) > now() || (slot == 2 && usedFirst.getOrDefault(id, 0L) + 5000 > now()) || own > 0)) {
            AngelPlugin.subtitle(p, "Can't use ability: on cooldown" + (own > 0 ? " (" + (own / 1000 + 1) + "s)" : ""), NamedTextColor.RED);
            return;
        }
        if (!body.getAsBoolean() || testers.contains(id)) return;
        global.put(id, now() + 4000);
        if (slot == 1) usedFirst.put(id, now());
        cooldowns.put(id + key, now() + seconds * 1000L);
    }

    private final Set<UUID> testers = new HashSet<>();

    public void resetCooldowns(Player p) {
        UUID id = p.getUniqueId();
        global.remove(id);
        usedFirst.remove(id);
        cooldowns.keySet().removeIf(k -> k.startsWith(id.toString()));
    }

    public boolean toggleTestMode(Player p) {
        resetCooldowns(p);
        if (testers.remove(p.getUniqueId())) return false;
        testers.add(p.getUniqueId());
        return true;
    }

    public long secondsLeft(Player p, String key) {
        long ms = cooldowns.getOrDefault(p.getUniqueId() + key, 0L) - now();
        return ms > 0 ? ms / 1000 + 1 : 0;
    }

    public void use(Player p, int slot) {
        AngelPlugin.Data d = plugin.data(p);
        if (d.type.mythic()) { plugin.mythics.ability(p, slot); return; }
        if (plugin.fallen(p)) { AngelPlugin.msg(p, "Fallen angels have no powers."); return; }
        if (d.energy < 2) { AngelPlugin.msg(p, "You need +2 Divine Energy."); return; }
        if (slot == 2 && !d.upgraded) { AngelPlugin.msg(p, "Use a Divine Blessing to unlock ability 2."); return; }
        // Nature's Echo: the second press fires the charged beam
        if (d.type == Type.FOREST && slot == 2 && echo.containsKey(p.getUniqueId())) { fireEcho(p); return; }
        cast(p, d.type.name() + slot, slot, slot == 1 ? d.type.cd1 : d.type.cd2, () -> {
            switch (d.type) {
                case FROST -> { if (slot == 1) judgment(p); else shards(p); }
                case WIND -> { if (slot == 1) rush(p); else vortex(p); }
                case GRAVITY -> { if (slot == 1) pull(p); else startGrab(p); }
                case WATER -> { if (slot == 1) flood(p); else wave(p); }
                case LIFE -> { if (slot == 1) heartHarvest(p); else detection(p); }
                case FIRE -> { if (slot == 1) solarFlame(p); else meteors(p); }
                case FOREST -> { if (slot == 1) rootSnare(p); else chargeEcho(p); }
                default -> { return false; }
            }
            return true;
        });
    }

    // ---- Frost ----
    private void judgment(Player p) {
        Location c = p.getLocation();
        Color ice = Type.FROST.color;
        plugin.repeat(5, 20, i -> {
            // snowflake symbol: 6 spokes with side branches, inside two rings
            for (int s = 0; s < 6; s++) {
                Vector dir = new Vector(1, 0, 0).rotateAroundY(Math.PI / 3 * s);
                for (double r = 1; r <= 15; r += 0.7) Fx.dust(c.clone().add(dir.clone().multiply(r)).add(0, .1, 0), ice, 1.6f, 1, 0);
                for (double base : new double[]{6, 11})
                    for (int side : new int[]{-1, 1})
                        for (double r = 0.5; r <= 3; r += 0.5)
                            Fx.dust(c.clone().add(dir.clone().multiply(base)).add(dir.clone().rotateAroundY(side * 0.8).multiply(r)).add(0, .1, 0), Color.WHITE, 1.4f, 1, 0);
            }
            Fx.ring(c, 15, ice);
            Fx.ring(c, 3, Color.WHITE);
            return true;
        }, null);
        List<LivingEntity> hit = Fx.targets(plugin, p, c, 15, true);
        hit.forEach(e -> freeze(e, 5));
        Fx.sound(c, Sound.BLOCK_BEACON_ACTIVATE, 1.6f);
        plugin.later(100, () -> {
            Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 0.6f);
            hit.forEach(e -> {
                frozen.remove(e.getUniqueId());
                e.getWorld().spawnParticle(Particle.BLOCK, e.getLocation().add(0, 1, 0), 60, .5, 1, .5, Material.ICE.createBlockData());
                Fx.hurt(p, e, 3);
            });
        });
    }

    private void shards(Player p) {
        AngelPlugin.msg(p, "10 ice shards!");
        plugin.repeat(4, 10, i -> {
            if (!p.isOnline() || p.isDead()) return false;
            projectile(p, p.getEyeLocation(), p.getEyeLocation().getDirection(), Color.fromRGB(150, 220, 255), 0.5, false);
            Fx.sound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.8f);
            return true;
        }, null);
    }

    /** Particle projectile. */
    void projectile(Player p, Location start, Vector direction, Color color, double hearts, boolean freezing) {
        Location l = start.clone();
        Vector v = direction.clone().normalize().multiply(1.5);
        plugin.repeat(1, 30, i -> {
            l.add(v);
            if (l.getBlock().getType().isOccluding()) return false;
            Fx.dust(l, color, 1.8f, 6, .1);
            var hit = Fx.targets(plugin, p, l.clone().subtract(0, 1, 0), 1.6, true);
            if (hit.isEmpty()) return true;
            LivingEntity e = hit.get(0);
            Fx.hurt(p, e, hearts);
            if (freezing) { e.setFreezeTicks(e.getMaxFreezeTicks() + 60); Fx.effect(e, PotionEffectType.SLOWNESS, 60, 2); }
            return false;
        }, null);
    }

    // ---- Wind ----
    private void rush(Player p) {
        Location start = p.getLocation();
        Vector dir = start.getDirection().normalize();
        Fx.sound(start, Sound.ENTITY_BREEZE_SHOOT, 1);
        plugin.repeat(1, 10, i -> {
            if (p.getLocation().distanceSquared(start) >= 400) return false;
            p.setVelocity(dir.clone().multiply(2));
            p.setFallDistance(0);
            Fx.dust(p.getLocation().add(0, 1, 0), Color.WHITE, 1.8f, 15, .4);
            Fx.dust(p.getLocation().add(0, 1, 0), Color.YELLOW, 1.8f, 15, .4);
            return true;
        }, () -> p.setVelocity(dir.clone().multiply(.3)));
    }

    private void vortex(Player p) {
        List<LivingEntity> hit = Fx.targets(plugin, p, p.getLocation(), 10, true);
        Fx.sound(p.getLocation(), Sound.ENTITY_BREEZE_SHOOT, 0.5f);
        plugin.repeat(2, 40, i -> {
            Location c = p.getLocation();
            for (double y = 0; y < 5; y += .35) {
                double a = i * .7 + y * 2, r = .5 + y * .5;
                Fx.dust(c.clone().add(Math.cos(a) * r, y, Math.sin(a) * r), y % .7 < .35 ? Color.WHITE : Color.GRAY, 1.5f, 1, 0);
            }
            for (LivingEntity e : hit) {
                if (e.isDead() || !e.getWorld().equals(c.getWorld())) continue;
                Vector v = c.toVector().subtract(e.getLocation().toVector());
                v.setY(0);
                if (v.lengthSquared() > 4) v.normalize().multiply(.45); else v.multiply(0);
                e.setVelocity(v.setY(.22));
                if (i % 10 == 5) {
                    Fx.spawn(e.getLocation().add(0, 1, 0), Particle.SWEEP_ATTACK, 1, 0);
                    Fx.hurt(p, e, 1);
                }
            }
            return true;
        }, null);
    }

    // ---- Gravity ----
    private void pull(Player p) {
        List<LivingEntity> hit = Fx.targets(plugin, p, p.getLocation(), 10, true);
        NamespacedKey key = new NamespacedKey(plugin, "nojump");
        for (LivingEntity e : hit) {
            Fx.effect(e, PotionEffectType.GLOWING, 100, 1);
            Fx.effect(e, PotionEffectType.SLOWNESS, 180, 2);
            var jump = e.getAttribute(Attribute.JUMP_STRENGTH);
            if (jump != null) {
                jump.removeModifier(key);
                jump.addTransientModifier(new AttributeModifier(key, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
            }
            if (e instanceof Player t) t.setCooldown(Material.WIND_CHARGE, 100);
        }
        plugin.repeat(2, 50, i -> {
            Fx.ring(p.getLocation(), 10 - (i % 10), Type.GRAVITY.color);
            for (LivingEntity e : hit) {
                if (e.isDead() || !e.getWorld().equals(p.getWorld())) continue;
                Vector v = p.getLocation().toVector().subtract(e.getLocation().toVector());
                if (v.lengthSquared() > 4) e.setVelocity(v.normalize().multiply(.3).setY(Math.min(0, e.getVelocity().getY())));
            }
            return true;
        }, () -> hit.forEach(e -> {
            var jump = e.getAttribute(Attribute.JUMP_STRENGTH);
            if (jump != null) jump.removeModifier(key);
        }));
    }

    private void startGrab(Player p) {
        Grab g = new Grab();
        g.until = now() + 30_000;
        grabs.put(p.getUniqueId(), g);
        AngelPlugin.msg(p, "Left-click a block to grab it, left-click again to throw. Sneak + left-click places it. 3 blocks, 30s.");
        plugin.repeat(1, 600, i -> {
            if (grabs.get(p.getUniqueId()) != g || !p.isOnline() || p.isDead()) return false;
            if (g.held != null) g.held.teleport(p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(3)).subtract(.5, .5, .5));
            return g.left > 0 || g.held != null;
        }, () -> endGrab(p.getUniqueId(), g));
    }

    private void endGrab(UUID id, Grab g) {
        if (g.held != null) { settle(g.held.getLocation().add(.5, .5, .5), g.data); g.held.remove(); g.held = null; }
        grabs.remove(id, g);
    }

    private void settle(Location l, org.bukkit.block.data.BlockData data) {
        Block b = l.getBlock();
        if (b.getType().isAir()) b.setBlockData(data);
        else l.getWorld().dropItemNaturally(l, new ItemStack(data.getMaterial()));
    }

    @EventHandler
    public void onGrabClick(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        Grab g = grabs.get(p.getUniqueId());
        if (g == null || e.getHand() != EquipmentSlot.HAND || g.until < now() || e.getAction() == Action.PHYSICAL) return;
        boolean left = e.getAction().isLeftClick();
        Vector dir = p.getEyeLocation().getDirection();
        if (g.held == null) {
            if (!left || g.left <= 0) return;
            var ray = p.rayTraceBlocks(15);
            Block b = ray == null ? null : ray.getHitBlock();
            if (b == null || b.getState() instanceof TileState || b.getType().getHardness() < 0 || b.getType().getHardness() > 25 || !b.getType().isItem()) return;
            BlockBreakEvent check = new BlockBreakEvent(b, p); // lets protection plugins say no
            Bukkit.getPluginManager().callEvent(check);
            if (check.isCancelled()) return;
            e.setCancelled(true);
            g.data = b.getBlockData();
            b.setType(Material.AIR);
            g.held = p.getWorld().spawn(b.getLocation(), BlockDisplay.class, x -> { x.setBlock(g.data); x.setPersistent(false); x.setTeleportDuration(1); });
            g.left--;
            return;
        }
        e.setCancelled(true);
        BlockDisplay held = g.held;
        g.held = null;
        if (!left || p.isSneaking()) { // place / clutch
            var ray = p.rayTraceBlocks(5);
            Location at = ray != null && ray.getHitBlock() != null && ray.getHitBlockFace() != null
                    ? ray.getHitBlock().getRelative(ray.getHitBlockFace()).getLocation()
                    : p.getEyeLocation().add(dir.clone().multiply(3));
            settle(at, g.data);
            held.remove();
            return;
        }
        Location l = p.getEyeLocation().add(dir.clone().multiply(3));
        Vector v = dir.clone().multiply(1.4);
        var data = g.data;
        plugin.repeat(1, 60, i -> {
            l.add(v);
            v.setY(v.getY() - .03);
            held.teleport(l.clone().subtract(.5, .5, .5));
            var hit = Fx.targets(plugin, p, l.clone().subtract(0, 1, 0), 1.6, true);
            if (!hit.isEmpty()) { Fx.hurt(p, hit.get(0), 2); return false; }
            return !l.getBlock().getType().isSolid();
        }, () -> { settle(l.clone().subtract(v), data); held.remove(); });
    }

    // ---- Water ----
    private void flood(Player p) {
        List<LivingEntity> hit = Fx.targets(plugin, p, p.getLocation(), 10, true);
        plugin.repeat(10, 10, i -> {
            Fx.ring(p.getLocation(), 10, Type.WATER.color);
            for (LivingEntity e : hit) {
                if (e.isDead()) continue;
                e.setRemainingAir(0);
                Location head = e.getEyeLocation();
                Fx.spawn(head, Particle.BUBBLE_POP, 30, .4);
                Fx.spawn(head, Particle.SPLASH, 30, .4);
                Fx.dust(head, Color.BLUE, 1.5f, 15, .5);
                if (i % 2 == 1) Fx.hurt(p, e, 0.5);
            }
            return true;
        }, null);
    }

    private void wave(Player p) {
        Location start = p.getLocation();
        Vector f = start.getDirection().setY(0);
        if (f.lengthSquared() < .01) f = new Vector(0, 0, 1);
        Vector forward = f.normalize(), side = new Vector(-forward.getZ(), 0, forward.getX());
        Set<LivingEntity> damaged = new HashSet<>();
        plugin.repeat(3, 10, i -> {
            Location c = start.clone().add(forward.clone().multiply(i + 1));
            for (double w = -3; w <= 3; w += .5) {
                double h = 2.5 - Math.abs(w) * .4;
                for (double y = 0; y <= h; y += .5)
                    Fx.dust(c.clone().add(side.clone().multiply(w)).add(0, y, 0), y > h - .5 ? Color.WHITE : y > h / 2 ? Color.AQUA : Color.BLUE, 1.6f, 1, .1);
            }
            Fx.sound(c, Sound.ENTITY_GENERIC_SPLASH, .7f);
            for (LivingEntity e : Fx.targets(plugin, p, c, 3, true)) {
                e.setVelocity(forward.clone().multiply(.9).setY(.25));
                if (damaged.add(e)) Fx.hurt(p, e, 4);
            }
            return true;
        }, null);
    }

    // ---- Life ----
    private void heartHarvest(Player p) {
        harvest.put(p.getUniqueId(), now() + 15_000);
        AngelPlugin.msg(p, "Heart Harvest: critical hits steal hearts for 15s.");
        Fx.spawn(p.getLocation().add(0, 1, 0), Particle.HEART, 20, .6);
    }

    private void detection(Player p) {
        List<LivingEntity> hit = Fx.targets(plugin, p, p.getLocation(), 150, false);
        hit.forEach(e -> Fx.effect(e, PotionEffectType.GLOWING, 300, 1));
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.4f);
        plugin.repeat(10, 30, i -> {
            for (LivingEntity e : hit) {
                if (e.isDead() || !e.getWorld().equals(p.getWorld())) continue;
                Location from = p.getLocation().add(0, 1, 0);
                Vector d = e.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
                double len = Math.min(d.length(), 30);
                if (len < 1) continue;
                d.normalize();
                Vector a = d.clone().crossProduct(Math.abs(d.getY()) > .9 ? new Vector(1, 0, 0) : new Vector(0, 1, 0)).normalize();
                for (double s = 2; s < len; s += 3)
                    for (int k = 0; k < 12; k++)
                        Fx.dust(from.clone().add(d.clone().multiply(s)).add(a.clone().rotateAroundAxis(d, k * Math.PI / 6).multiply(.7)), Type.LIFE.color, 1f, 1, 0);
            }
            return true;
        }, null);
    }

    // ---- Fire ----
    private void solarFlame(Player p) {
        Location c = p.getLocation();
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) for (int y = -2; y <= 3; y++) {
            if (x * x + z * z > 100) continue;
            Block b = c.getBlock().getRelative(x, y, z);
            if (b.getType() == Material.WATER) b.setType(Material.AIR);
            else if (b.getBlockData() instanceof Waterlogged w && w.isWaterlogged()) { w.setWaterlogged(false); b.setBlockData(w); }
        }
        List<LivingEntity> hit = Fx.targets(plugin, p, c, 10, true);
        hit.forEach(e -> burning.put(e.getUniqueId(), now() + 10_000));
        Fx.sound(c, Sound.ITEM_FIRECHARGE_USE, .6f);
        plugin.repeat(4, 50, i -> {
            for (int a = 0; a < 360; a += 8)
                Fx.spawn(c.clone().add(Math.cos(Math.toRadians(a)) * 10, .2, Math.sin(Math.toRadians(a)) * 10), Particle.FLAME, 2, .1);
            hit.forEach(e -> { if (!e.isDead()) e.setFireTicks(Math.max(e.getFireTicks(), 40)); });
            return true;
        }, null);
    }

    private void meteors(Player p) {
        Location c = p.getLocation();
        var rng = ThreadLocalRandom.current();
        plugin.repeat(4, 30, i -> {
            List<LivingEntity> near = Fx.targets(plugin, p, c, 20, true);
            Location target = !near.isEmpty() && i % 2 == 0 ? near.get(rng.nextInt(near.size())).getLocation()
                    : c.clone().add(rng.nextDouble(-20, 20), 0, rng.nextDouble(-20, 20));
            Location l = target.clone().add(4, 16, 0);
            Vector v = target.toVector().subtract(l.toVector()).multiply(1.0 / 12);
            plugin.repeat(1, 12, t -> {
                l.add(v);
                Fx.spawn(l, Particle.FLAME, 25, .5);
                Fx.spawn(l, Particle.LARGE_SMOKE, 8, .3);
                Fx.spawn(l, Particle.LAVA, 3, .3);
                return true;
            }, () -> {
                Fx.spawn(target, Particle.EXPLOSION, 1, 0);
                Fx.sound(target, Sound.ENTITY_GENERIC_EXPLODE, 1.3f);
                Fx.targets(plugin, p, target, 3, true).forEach(e -> Fx.hurt(p, e, 0.5));
            });
            return true;
        }, null);
    }

    // ---- Forest ----
    private void rootSnare(Player p) {
        Fx.ring(p.getLocation(), 8, Type.FOREST.color);
        for (LivingEntity e : Fx.targets(plugin, p, p.getLocation(), 8, true)) {
            root(e, 3);
            Fx.hurt(p, e, 1);
            Fx.spawn(e.getLocation(), Particle.HAPPY_VILLAGER, 40, .6);
        }
        Fx.sound(p.getLocation(), Sound.BLOCK_ROOTS_BREAK, .5f);
    }

    private void chargeEcho(Player p) {
        int used = 0;
        for (ItemStack i : p.getInventory().getContents()) {
            while (used < 4 && i != null && i.getAmount() > 0 && plugin.items.is(i, "wardenheart")) { i.setAmount(i.getAmount() - 1); used++; }
        }
        double full = 2.5 + (7 - 2.5) * used / 4.0;
        long start = now();
        echo.put(p.getUniqueId(), start);
        echoPower.put(p.getUniqueId(), full);
        plugin.repeat(10, Integer.MAX_VALUE, i -> {
            if (!Long.valueOf(start).equals(echo.get(p.getUniqueId())) || !p.isOnline()) return false;
            AngelPlugin.subtitle(p, String.format("Nature's Echo: %.1f hearts - /ability 2 to fire", echoHearts(p)), NamedTextColor.GREEN);
            return true;
        }, null);
    }

    /** Full power for 2s, then falls to half over 25s. */
    private double echoHearts(Player p) {
        double held = Math.max(0, (now() - echo.get(p.getUniqueId())) / 1000.0 - 2);
        return echoPower.get(p.getUniqueId()) * (1 - .5 * Math.min(1, held / 25));
    }

    private void fireEcho(Player p) {
        double hearts = echoHearts(p);
        echo.remove(p.getUniqueId());
        cooldowns.put(p.getUniqueId() + "FOREST2", now() + Type.FOREST.cd2 * 1000L);
        global.put(p.getUniqueId(), now() + 4000);
        if (testers.contains(p.getUniqueId())) resetCooldowns(p);
        Fx.beam(plugin, p, hearts, 30);
    }

    // ---- freeze / root / burning rules ----
    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (isFrozen(p)) {
            Location f = e.getFrom();
            e.setTo(f);
        } else if (active(rooted, p)) {
            Location to = e.getTo().clone();
            to.setX(e.getFrom().getX());
            to.setZ(e.getFrom().getZ());
            to.setY(Math.min(to.getY(), e.getFrom().getY()));
            e.setTo(to);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onFrozenInteract(PlayerInteractEvent e) {
        if (!isFrozen(e.getPlayer())) return;
        ItemStack i = e.getItem();
        boolean gap = i != null && (i.getType() == Material.GOLDEN_APPLE || i.getType() == Material.ENCHANTED_GOLDEN_APPLE);
        e.setUseInteractedBlock(Event.Result.DENY);
        if (!gap) e.setUseItemInHand(Event.Result.DENY);
    }

    @EventHandler
    public void onFrozenAttack(EntityDamageByEntityEvent e) {
        if (!Fx.abilityDamage && isFrozen(e.getDamager())) e.setCancelled(true);
    }

    @EventHandler
    public void onFrozenBreak(BlockBreakEvent e) { if (isFrozen(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onFrozenTeleport(PlayerTeleportEvent e) {
        if (isFrozen(e.getPlayer()) && e.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) e.setCancelled(true);
    }

    @EventHandler
    public void onFrozenCommand(PlayerCommandPreprocessEvent e) {
        if (isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        UUID id = e.getEntity().getUniqueId();
        frozen.remove(id); rooted.remove(id); burning.remove(id); echo.remove(id);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Grab g = grabs.get(e.getPlayer().getUniqueId());
        if (g != null) endGrab(e.getPlayer().getUniqueId(), g);
        echo.remove(e.getPlayer().getUniqueId());
    }

    public void cleanup() { new HashMap<>(grabs).forEach(this::endGrab); }
}
