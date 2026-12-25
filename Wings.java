package me.angels;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Wings and halo made of block displays. No resource pack needed. */
public class Wings {
    private record Model(String look, List<Display> parts) {}

    private final AngelPlugin plugin;
    private final Map<UUID, Model> models = new HashMap<>();

    public Wings(AngelPlugin plugin) {
        this.plugin = plugin;
        plugin.every(1, this::tick);
    }

    private void tick() {
        models.keySet().removeIf(id -> {
            if (Bukkit.getPlayer(id) != null) return false;
            models.get(id).parts.forEach(Entity::remove);
            return true;
        });
        for (Player p : Bukkit.getOnlinePlayers()) update(p);
    }

    private void update(Player p) {
        AngelPlugin.Data d = plugin.data(p);
        boolean fallen = plugin.fallen(p);
        int energy = d.type.mythic() ? 3 : d.energy;
        boolean visible = d.wings && !p.isDead() && !p.isInvisible() && p.getGameMode() != GameMode.SPECTATOR
                && !p.isGliding() && !p.isSwimming() && !p.isSleeping() && (fallen || energy > 0);
        String look = d.type.name() + energy + (d.upgraded || d.type.mythic()) + fallen + plugin.pack();
        Model model = models.get(p.getUniqueId());
        if (model != null && (!visible || !model.look.equals(look)
                || model.parts.stream().anyMatch(x -> !x.isValid() || !p.equals(x.getVehicle())))) {
            model.parts.forEach(Entity::remove);
            models.remove(p.getUniqueId());
            model = null;
        }
        if (!visible) return;
        if (model == null) {
            model = new Model(look, plugin.pack() ? textured(p, d, energy, fallen) : build(p, p.getLocation(), d, energy, fallen));
            model.parts.forEach(p::addPassenger);
            models.put(p.getUniqueId(), model);
        }
        for (Display part : model.parts) part.setRotation(p.getBodyYaw(), 0);
    }

    /** Wings and halo drawn by the resource pack. */
    private List<Display> textured(Player p, AngelPlugin.Data d, int energy, boolean fallen) {
        List<Display> parts = new ArrayList<>();
        float size = fallen || energy == 1 ? .65f : 1f;
        int count = !fallen && (d.upgraded || d.type.mythic()) ? 4 : 2;
        String name = fallen ? "fallen" : d.type.name().toLowerCase(Locale.ROOT);
        parts.add(flat(p, "wings_" + name + "_" + count, new Vector3f(0, -.5f - .4f * size, -.3f), new Vector3f(3.2f * size, 3.2f * size, 1)));
        if (!fallen && energy >= 3) parts.add(flat(p, "halo", new Vector3f(0, .35f, 0), new Vector3f(.8f, 1, .8f)));
        return parts;
    }

    private Display flat(Player p, String model, Vector3f pos, Vector3f scale) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        meta.setItemModel(new NamespacedKey("angels", model));
        item.setItemMeta(meta);
        return p.getWorld().spawn(p.getLocation(), ItemDisplay.class, x -> {
            x.setItemStack(item);
            x.setPersistent(false);
            x.setTeleportDuration(2);
            x.setBrightness(new Display.Brightness(15, 15));
            x.setTransformation(new Transformation(pos, new Quaternionf(), scale, new Quaternionf()));
        });
    }

    private Material material(Type t) {
        return switch (t) {
            case FROST -> Material.LIGHT_BLUE_CONCRETE;
            case WIND -> Material.LIGHT_GRAY_CONCRETE;
            case GRAVITY -> Material.PURPLE_CONCRETE;
            case WATER -> Material.BLUE_CONCRETE;
            case LIFE -> Material.PINK_CONCRETE;
            case FIRE -> Material.ORANGE_CONCRETE;
            case FOREST -> Material.LIME_CONCRETE;
            case DEMIGOD -> Material.GOLD_BLOCK;
            case ARCHANGEL -> Material.YELLOW_CONCRETE;
        };
    }

    private List<Display> build(Player p, Location at, AngelPlugin.Data d, int energy, boolean fallen) {
        List<Display> parts = new ArrayList<>();
        Material main = fallen ? Material.BLACK_CONCRETE : material(d.type);
        Material edge = fallen ? Material.GRAY_CONCRETE : Material.WHITE_CONCRETE;
        // a fallen angel keeps small, dark wings
        float size = fallen || energy == 1 ? .6f : 1f;
        boolean four = !fallen && (d.upgraded || d.type.mythic());
        for (int side : new int[]{-1, 1}) {
            wing(parts, p, at, side, size, 1.3f, 30, main, edge);
            if (four) wing(parts, p, at, side, size * .7f, 1.0f, -20, main, edge);
        }
        if (!fallen && energy >= 3) {
            for (int i = 0; i < 12; i++) {
                double a = Math.PI * 2 * i / 12;
                Vector3f pos = new Vector3f((float) Math.cos(a) * .35f - .05f, 2.15f, (float) Math.sin(a) * .35f - .05f);
                parts.add(part(p, at, Material.GOLD_BLOCK, pos, new Quaternionf(), new Vector3f(.1f, .05f, .1f)));
            }
        }
        return parts;
    }

    /** One wing: a bone going up and out, with feathers hanging from it. */
    private void wing(List<Display> parts, Player p, Location at, int side, float size, float height, int lift, Material main, Material edge) {
        double slope = Math.toRadians(lift);
        Vector3f root = new Vector3f(side * .12f, height, -.28f);
        stick(parts, p, at, edge, root, side, slope, 1.15f * size, .13f * size);
        for (int k = 0; k < 6; k++) {
            float along = (.12f + .2f * k) * size;
            Vector3f anchor = new Vector3f(root.x + side * along * (float) Math.cos(slope), root.y + along * (float) Math.sin(slope), -.3f - .012f * k);
            double angle = Math.toRadians(-85 + k * 15 + Math.min(0, lift));
            stick(parts, p, at, main, anchor, side, angle, (.55f + .09f * k) * size, .15f * size);
            float tip = (.55f + .09f * k) * size;
            Vector3f end = new Vector3f(anchor.x + side * tip * (float) Math.cos(angle), anchor.y + tip * (float) Math.sin(angle), anchor.z);
            stick(parts, p, at, edge, end, side, angle, .18f * size, .1f * size);
        }
    }

    /** A thin bar starting at `from`, pointing outwards at `angle` above horizontal. */
    private void stick(List<Display> parts, Player p, Location at, Material m, Vector3f from, int side, double angle, float length, float width) {
        float a = (float) (side > 0 ? angle : Math.PI - angle);
        Quaternionf turn = new Quaternionf().rotationZ(a);
        Vector3f offset = turn.transform(new Vector3f(0, -width / 2, -.02f));
        parts.add(part(p, at, m, new Vector3f(from).add(offset), turn, new Vector3f(length, width, .04f)));
    }

    private BlockDisplay part(Player p, Location at, Material m, Vector3f pos, Quaternionf turn, Vector3f scale) {
        Vector3f mounted = new Vector3f(pos).sub(0, 1.8f, 0);
        return p.getWorld().spawn(at, BlockDisplay.class, x -> {
            x.setBlock(m.createBlockData());
            x.setPersistent(false);
            x.setTeleportDuration(2);
            x.setBrightness(new Display.Brightness(15, 15));
            x.setTransformation(new Transformation(mounted, turn, scale, new Quaternionf()));
        });
    }

    public void cleanup() {
        models.values().forEach(m -> m.parts.forEach(Entity::remove));
        models.clear();
    }
}
