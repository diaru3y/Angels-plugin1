package me.angels;

import org.bukkit.Color;

public enum Type {
    FROST("Frost Angel", Color.fromRGB(150, 220, 255), 40, 80),
    WIND("Wind Angel", Color.fromRGB(220, 220, 220), 45, 180),
    GRAVITY("Gravity Angel", Color.fromRGB(150, 110, 255), 120, 180),
    WATER("Water Angel", Color.fromRGB(40, 110, 255), 120, 150),
    LIFE("Life Angel", Color.fromRGB(255, 120, 180), 150, 300),
    FIRE("Fire Angel", Color.fromRGB(255, 110, 20), 105, 120),
    FOREST("Forest Angel", Color.fromRGB(60, 190, 70), 60, 120),
    DEMIGOD("DemiGod", Color.fromRGB(255, 200, 40), 0, 0),
    ARCHANGEL("Arch Angel", Color.fromRGB(255, 250, 210), 120, 90);

    public final String title;
    public final Color color;
    /** Cooldowns in seconds for ability 1 and 2 (DemiGod depends on the chosen power). */
    public final int cd1, cd2;

    Type(String title, Color color, int cd1, int cd2) {
        this.title = title; this.color = color; this.cd1 = cd1; this.cd2 = cd2;
    }

    public boolean mythic() { return this == DEMIGOD || this == ARCHANGEL; }
}
