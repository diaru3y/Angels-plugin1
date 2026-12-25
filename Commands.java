package me.angels;

import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Husk;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** /angel. Every admin command works on yourself if no player name is given. */
public class Commands implements TabExecutor {
    private static final String DUMMY = "angeldummy";
    private static final List<String> OPEN = List.of("help", "info", "menu", "hud", "wings", "trust", "untrust");
    private static final List<String> ADMIN = List.of("give", "item", "energy", "upgrade", "max", "reset", "reroll", "cooldown", "testmode", "dummy", "pack");
    private static final List<String> TYPES = List.of("frost", "wind", "gravity", "water", "life", "fire", "forest", "demigod", "archangel", "corruptedblade");
    private static final List<String> ITEMS = List.of("upgrader", "rebirth", "wardenheart", "holybow", "blade", "relic", "all");

    private final AngelPlugin plugin;

    public Commands(AngelPlugin plugin) { this.plugin = plugin; }

    private static void say(CommandSender s, String text) { s.sendMessage(Component.text(text)); }

    void help(CommandSender s) {
        say(s, "/ability 1 | 2 - use an ability (3 for the Corrupted Blade)");
        say(s, "/trust <name> | /untrust <name> - your powers skip trusted players");
        if (!s.hasPermission("angels.admin")) return;
        say(s, "Operator commands ([name] is optional, empty means you):");
        say(s, "/gui - choose your angel from a menu");
        say(s, "/angel info | menu | hud | wings");
        say(s, "/angel give [name] <type> - change angel type");
        say(s, "/angel item [name] <upgrader|rebirth|wardenheart|holybow|blade|relic|all>");
        say(s, "/angel energy [name] <-3..3>");
        say(s, "/angel upgrade | max | reset | reroll | cooldown [name]");
        say(s, "/angel testmode - no cooldowns for you");
        say(s, "/angel dummy [clear] - spawn a test target");
        say(s, "/angel pack on|off - use the resource pack textures");
        say(s, "/shield block | unblock");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        // /trust <name> and /untrust <name> are shortcuts for /angel trust and /angel untrust
        if (cmd.getName().equalsIgnoreCase("trust") || cmd.getName().equalsIgnoreCase("untrust")) {
            if (args.length != 1) return false;
            args = new String[]{cmd.getName().toLowerCase(), args[0]};
        }
        if (cmd.getName().equalsIgnoreCase("gui")) {
            if (sender instanceof Player p && p.hasPermission("angels.admin")) plugin.hud.open(p);
            else say(sender, "Only operators can use this.");
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase();
        boolean shortcut = cmd.getName().equalsIgnoreCase("trust") || cmd.getName().equalsIgnoreCase("untrust");
        if (!shortcut && !sender.hasPermission("angels.admin")) { say(sender, "Only operators can use this."); return true; }
        if (sub.equals("help")) { help(sender); return true; }
        if (ADMIN.contains(sub)) {
            if (!sender.hasPermission("angels.admin")) { say(sender, "No permission."); return true; }
            admin(sender, sub, Arrays.copyOfRange(args, 1, args.length));
            return true;
        }
        if (!(sender instanceof Player p)) { say(sender, "Players only."); return true; }
        AngelPlugin.Data d = plugin.data(p);
        switch (sub) {
            case "info" -> AngelPlugin.msg(p, d.type.title + " | Divine Energy " + d.energy + (plugin.fallen(p) ? " (FALLEN)" : "") + (d.upgraded ? " | Upgraded" : ""));
            case "menu" -> plugin.hud.open(p);
            case "hud" -> plugin.hud.toggle(p);
            case "wings" -> { d.wings = !d.wings; AngelPlugin.msg(p, "Wings " + (d.wings ? "shown" : "hidden")); }
            case "trust", "untrust" -> {
                Player other = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : null;
                if (other == null) { AngelPlugin.msg(p, "Player not online."); return true; }
                if (sub.equals("trust")) d.trusted.add(other.getUniqueId().toString()); else d.trusted.remove(other.getUniqueId().toString());
                AngelPlugin.msg(p, other.getName() + " " + sub + "ed.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void admin(CommandSender sender, String sub, String[] rest) {
        if (sub.equals("dummy")) { dummy(sender, rest); return; }
        if (sub.equals("pack")) {
            if (rest.length != 1 || !(rest[0].equalsIgnoreCase("on") || rest[0].equalsIgnoreCase("off"))) { say(sender, "/angel pack on|off"); return; }
            plugin.getConfig().set("resource-pack", rest[0].equalsIgnoreCase("on"));
            plugin.saveConfig();
            say(sender, "Resource pack textures " + rest[0].toLowerCase() + ". Get new custom items to see the change on them.");
            return;
        }
        // optional player name first
        Player target = rest.length > 0 ? Bukkit.getPlayerExact(rest[0]) : null;
        if (target != null) rest = Arrays.copyOfRange(rest, 1, rest.length);
        else if (sender instanceof Player self) target = self;
        if (target == null) { say(sender, "Give a player name."); return; }
        String value = String.join("", rest).toLowerCase().replace("_", "");
        AngelPlugin.Data d = plugin.data(target);
        switch (sub) {
            case "energy" -> {
                try { d.energy = Math.max(-3, Math.min(3, Integer.parseInt(value))); }
                catch (NumberFormatException e) { say(sender, "Use a number from -3 to 3."); return; }
            }
            case "upgrade" -> d.upgraded = true;
            case "max" -> { d.energy = 3; d.upgraded = true; plugin.angels.resetCooldowns(target); }
            case "reset" -> { d.energy = 0; d.upgraded = false; plugin.angels.resetCooldowns(target); }
            case "reroll" -> d.type = plugin.randomBase(d.type);
            case "cooldown" -> plugin.angels.resetCooldowns(target);
            case "testmode" -> say(sender, "No cooldowns: " + (plugin.angels.toggleTestMode(target) ? "ON" : "OFF"));
            case "item" -> {
                List<ItemStack> give = switch (value) {
                    case "upgrader" -> List.of(plugin.items.upgrader());
                    case "rebirth" -> List.of(plugin.items.rebirth());
                    case "wardenheart" -> List.of(plugin.items.wardenHeart());
                    case "holybow" -> List.of(plugin.items.holyBow());
                    case "blade" -> List.of(plugin.items.blade());
                    case "relic" -> List.of(plugin.items.relic());
                    case "all" -> List.of(plugin.items.upgrader(), plugin.items.rebirth(), plugin.items.wardenHeart().asQuantity(4),
                            plugin.items.holyBow(), plugin.items.blade(), plugin.items.relic());
                    default -> null;
                };
                if (give == null) { say(sender, "Items: " + String.join(", ", ITEMS)); return; }
                for (ItemStack i : give) AngelPlugin.give(target, i);
            }
            case "give" -> {
                if (value.equals("corruptedblade")) { AngelPlugin.give(target, plugin.items.blade()); break; }
                Type type = null;
                for (Type x : Type.values()) {
                    String n = x.name().toLowerCase();
                    if (value.equals(n) || value.equals(n + "angel")) type = x;
                }
                if (type == null) { say(sender, "Types: " + String.join(", ", TYPES)); return; }
                d.type = type;
                if (type == Type.DEMIGOD) AngelPlugin.give(target, plugin.items.relic());
                if (type == Type.ARCHANGEL) AngelPlugin.give(target, plugin.items.holyBow());
            }
            default -> { }
        }
        plugin.save();
        say(sender, target.getName() + ": " + d.type.title + " | energy " + d.energy + (d.upgraded ? " | upgraded" : ""));
    }

    private void dummy(CommandSender sender, String[] rest) {
        if (!(sender instanceof Player p)) { say(sender, "Players only."); return; }
        if (rest.length > 0 && rest[0].equalsIgnoreCase("clear")) {
            p.getWorld().getEntities().stream().filter(e -> e.getScoreboardTags().contains(DUMMY)).forEach(Entity::remove);
            say(sender, "Dummies removed.");
            return;
        }
        p.getWorld().spawn(p.getLocation().add(p.getLocation().getDirection().setY(0).multiply(4)), Husk.class, h -> {
            h.addScoreboardTag(DUMMY);
            h.setAware(false);
            h.setPersistent(false);
            h.setRemoveWhenFarAway(false);
            h.customName(Component.text("Test Dummy"));
            h.setCustomNameVisible(true);
            h.getAttribute(Attribute.MAX_HEALTH).setBaseValue(200);
            h.setHealth(200);
        });
        say(sender, "Dummy spawned. /angel dummy clear removes them.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("angel")) return null; // suggests player names
        boolean admin = sender.hasPermission("angels.admin");
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(OPEN);
            if (admin) out.addAll(ADMIN);
        } else if (args.length <= 3) {
            String sub = args[0].toLowerCase();
            if (sub.equals("give")) out.addAll(TYPES);
            if (sub.equals("item")) out.addAll(ITEMS);
            if (sub.equals("energy")) out.addAll(List.of("-3", "-2", "-1", "0", "1", "2", "3"));
            if (sub.equals("dummy")) out.add("clear");
            if (sub.equals("pack")) out.addAll(List.of("on", "off"));
            if (args.length == 2) Bukkit.getOnlinePlayers().forEach(p -> out.add(p.getName()));
        }
        String typed = args[args.length - 1].toLowerCase();
        out.removeIf(s -> !s.toLowerCase().startsWith(typed));
        return out;
    }
}
