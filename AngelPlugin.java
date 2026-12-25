package me.angels;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

public class AngelPlugin extends JavaPlugin {
    public static class Data {
        public Type type;
        public int energy;
        public boolean upgraded, wings = true;
        public int god; // DemiGod power: 0 lightning, 1 ice, 2 psychic, 3 strength
        public final Set<String> trusted = new HashSet<>();
    }

    private final Map<UUID, Data> players = new HashMap<>();
    private File file;
    private YamlConfiguration store;
    public Items items;
    public Angels angels;
    public Mythics mythics;
    public Hud hud;
    private Wings wings;
    public Commands commands;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        file = new File(getDataFolder(), "data.yml");
        store = YamlConfiguration.loadConfiguration(file);
        items = new Items(this);
        angels = new Angels(this);
        mythics = new Mythics(this);
        hud = new Hud(this);
        for (Object l : new Object[]{angels, mythics, new Passives(this), new Rules(this), hud}) {
            getServer().getPluginManager().registerEvents((org.bukkit.event.Listener) l, this);
        }
        items.registerRecipes();
        wings = new Wings(this);
        commands = new Commands(this);
        for (String n : new String[]{"trust", "untrust", "gui"}) getCommand(n).setExecutor(commands);
        getCommand("angel").setExecutor(commands);
        getCommand("angel").setTabCompleter(commands);
        every(20 * 60, this::save);
    }

    @Override
    public void onDisable() {
        wings.cleanup();
        angels.cleanup();
        mythics.cleanup();
        save();
    }

    public void every(int ticks, Runnable r) { getServer().getScheduler().runTaskTimer(this, r, ticks, ticks); }

    public void later(int ticks, Runnable r) { getServer().getScheduler().runTaskLater(this, r, ticks); }

    public interface Tick { boolean run(int i); }

    /** Runs every `period` ticks, `times` times, or until the body returns false. end always runs once. */
    public void repeat(int period, int times, Tick body, Runnable end) {
        new BukkitRunnable() {
            int i;
            @Override public void run() {
                if (i >= times || !body.run(i++)) {
                    cancel();
                    if (end != null) end.run();
                }
            }
        }.runTaskTimer(this, 0, period);
    }

    public Data data(Player p) {
        return players.computeIfAbsent(p.getUniqueId(), id -> {
            Data d = new Data();
            String k = id.toString();
            if (store.contains(k + ".type")) {
                d.type = Type.valueOf(store.getString(k + ".type"));
                d.energy = store.getInt(k + ".energy");
                d.upgraded = store.getBoolean(k + ".upgraded");
                d.wings = store.getBoolean(k + ".wings", true);
                d.god = store.getInt(k + ".god");
                d.trusted.addAll(store.getStringList(k + ".trusted"));
            } else {
                d.type = randomBase(null);
            }
            return d;
        });
    }

    public void save() {
        players.forEach((id, d) -> {
            String k = id.toString();
            store.set(k + ".type", d.type.name());
            store.set(k + ".energy", d.energy);
            store.set(k + ".upgraded", d.upgraded);
            store.set(k + ".wings", d.wings);
            store.set(k + ".god", d.god);
            store.set(k + ".trusted", new ArrayList<>(d.trusted));
        });
        try { store.save(file); } catch (IOException e) { getLogger().severe("Could not save data.yml: " + e.getMessage()); }
    }

    /** All 7 base angels have equal chances. */
    public Type randomBase(Type not) {
        List<Type> list = new ArrayList<>(Arrays.stream(Type.values()).filter(t -> !t.mythic() && t != not).toList());
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    public boolean fallen(Player p) { Data d = data(p); return !d.type.mythic() && d.energy <= -3; }

    /** True if the player is this type and has its passive (+1 energy; mythics always). */
    public boolean passive(Player p, Type t) {
        Data d = data(p);
        return d.type == t && (t.mythic() || d.energy >= 1);
    }

    public boolean trusts(Player owner, Player other) {
        return owner.equals(other) || data(owner).trusted.contains(other.getUniqueId().toString());
    }

    public static void msg(Player p, String text) { p.sendMessage(Component.text(text, NamedTextColor.GOLD)); }

    public static void subtitle(Player p, String text, NamedTextColor color) {
        p.showTitle(Title.title(Component.empty(), Component.text(text, color),
                Title.Times.times(java.time.Duration.ZERO, java.time.Duration.ofMillis(1200), java.time.Duration.ofMillis(300))));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String name = cmd.getName().toLowerCase();
        if (name.equals("shield")) {
            if (args.length != 1 || !(args[0].equalsIgnoreCase("block") || args[0].equalsIgnoreCase("unblock"))) return false;
            boolean on = args[0].equalsIgnoreCase("block");
            getConfig().set("shield-blocking", on);
            saveConfig();
            if (on) Bukkit.getOnlinePlayers().forEach(p -> p.setCooldown(Material.SHIELD, 0));
            sender.sendMessage("Shield blocking is now " + (on ? "ON" : "OFF") + ".");
            return true;
        }
        if (name.equals("ability")) {
            if (!(sender instanceof Player p) || args.length != 1) return false;
            boolean blade = items.is(p.getInventory().getItemInMainHand(), "blade");
            if (args[0].equals("1") || args[0].equals("2")) {
                if (blade) mythics.blade(p, Integer.parseInt(args[0])); else angels.use(p, Integer.parseInt(args[0]));
                return true;
            }
            if (args[0].equals("3") && blade) { mythics.blade(p, 3); return true; }
            return false;
        }
        return false;
    }

    /** True when the textures from AngelsPack.zip are switched on (/angel pack on). */
    public boolean pack() { return getConfig().getBoolean("resource-pack"); }

    public static void give(Player p, org.bukkit.inventory.ItemStack i) {
        p.getInventory().addItem(i).values().forEach(left -> p.getWorld().dropItem(p.getLocation(), left));
    }
}
