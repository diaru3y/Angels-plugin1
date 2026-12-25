package me.angels;

import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public class Items {
    private final AngelPlugin plugin;
    private final NamespacedKey id;

    public Items(AngelPlugin plugin) { this.plugin = plugin; this.id = new NamespacedKey(plugin, "item"); }

    private ItemStack make(Material m, String key, String name, NamedTextColor color) {
        ItemStack i = new ItemStack(m);
        ItemMeta meta = i.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        meta.getPersistentDataContainer().set(id, PersistentDataType.STRING, key);
        if (plugin.pack()) meta.setItemModel(new NamespacedKey("angels", key));
        else meta.setEnchantmentGlintOverride(true);
        i.setItemMeta(meta);
        return i;
    }

    public ItemStack upgrader() { return make(Material.ECHO_SHARD, "upgrader", "Divine Blessing", NamedTextColor.GOLD); }
    public ItemStack rebirth() { return make(Material.AMETHYST_SHARD, "rebirth", "Rebirth", NamedTextColor.LIGHT_PURPLE); }
    public ItemStack wardenHeart() { return make(Material.HEART_OF_THE_SEA, "wardenheart", "Warden Heart", NamedTextColor.DARK_AQUA); }
    public ItemStack blade() { return make(Material.NETHERITE_SWORD, "blade", "Corrupted Blade", NamedTextColor.DARK_RED); }
    public ItemStack relic() { return make(Material.BLAZE_ROD, "relic", "DemiGod Relic", NamedTextColor.YELLOW); }
    public ItemStack holyBow() { return make(Material.BOW, "holybow", "Holy Bow", NamedTextColor.WHITE); }

    public String idOf(ItemStack i) {
        if (i == null || !i.hasItemMeta()) return null;
        return i.getItemMeta().getPersistentDataContainer().get(id, PersistentDataType.STRING);
    }

    public boolean is(ItemStack i, String key) { return key.equals(idOf(i)); }

    public void registerRecipes() {
        register("upgrader", upgrader());
        register("rebirth", rebirth());
    }

    private void register(String name, ItemStack result) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("recipes." + name);
        if (s == null) return;
        ShapedRecipe r = new ShapedRecipe(new NamespacedKey(plugin, name), result);
        r.shape(s.getStringList("shape").toArray(new String[0]));
        for (Map.Entry<String, Object> e : s.getConfigurationSection("keys").getValues(false).entrySet()) {
            Material m = Material.matchMaterial(e.getValue().toString());
            if (m == null) { plugin.getLogger().warning("Bad material in recipe " + name + ": " + e.getValue()); return; }
            r.setIngredient(e.getKey().charAt(0), m);
        }
        plugin.getServer().addRecipe(r);
    }
}
