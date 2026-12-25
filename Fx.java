package me.angels;

import java.util.List;
import org.bukkit.*;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class Fx {
    private Fx() {}

    /** Set while ability damage is applied, so on-hit passives don't trigger from it. */
    public static boolean abilityDamage;

    public static void dust(Location l, Color c, float size, int count, double spread) {
        l.getWorld().spawnParticle(Particle.DUST, l, count, spread, spread, spread, 0, new Particle.DustOptions(c, size));
    }

    public static void spawn(Location l, Particle p, int count, double spread) {
        l.getWorld().spawnParticle(p, l, count, spread, spread, spread, 0.02);
    }

    public static void ring(Location c, double radius, Color color) {
        for (int a = 0; a < 360; a += 6) {
            double r = Math.toRadians(a);
            dust(c.clone().add(Math.cos(r) * radius, 0.1, Math.sin(r) * radius), color, 1.4f, 1, 0);
        }
    }

    public static void sound(Location l, Sound s, float pitch) { l.getWorld().playSound(l, s, 1.5f, pitch); }

    public static void effect(LivingEntity e, PotionEffectType t, int ticks, int level) {
        e.addPotionEffect(new PotionEffect(t, ticks, level - 1, false, true, true));
    }

    /** Ability damage in half-heart units x2 (hearts). Ignores armour, like magic. */
    public static void hurt(Player source, LivingEntity target, double hearts) {
        if (target.isDead()) return;
        abilityDamage = true;
        try {
            target.setNoDamageTicks(0);
            target.damage(hearts * 2, DamageSource.builder(DamageType.INDIRECT_MAGIC)
                    .withCausingEntity(source).withDirectEntity(source).build());
        } finally {
            abilityDamage = false;
        }
    }

    /** Living targets near a point: never the caster, trusted players, spectators or armour stands. */
    public static List<LivingEntity> targets(AngelPlugin plugin, Player caster, Location c, double radius, boolean mobs) {
        return c.getWorld().getNearbyLivingEntities(c, radius).stream()
                .filter(e -> !e.equals(caster) && !(e instanceof ArmorStand) && e.getLocation().distanceSquared(c) <= radius * radius)
                .filter(e -> e instanceof Player p
                        ? !plugin.trusts(caster, p) && p.getGameMode() != GameMode.SPECTATOR && p.getGameMode() != GameMode.CREATIVE
                        : mobs)
                .toList();
    }

    /** Sonic beam along the look direction. Hits the first target only. */
    public static void beam(AngelPlugin plugin, Player p, double hearts, int length) {
        Location l = p.getEyeLocation();
        var dir = l.getDirection().normalize();
        sound(l, Sound.ENTITY_WARDEN_SONIC_BOOM, 1);
        for (int i = 1; i <= length; i++) {
            Location at = l.clone().add(dir.clone().multiply(i));
            if (at.getBlock().getType().isOccluding()) return;
            spawn(at, Particle.SONIC_BOOM, 1, 0);
            var hit = targets(plugin, p, at, 2, true);
            if (!hit.isEmpty()) { hurt(p, hit.get(0), hearts); return; }
        }
    }
}
