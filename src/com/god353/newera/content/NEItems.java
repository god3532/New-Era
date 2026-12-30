package com.god353.newera.content;
import arc.graphics.Color;
import mindustry.type.Item;
public class NEItems {
    public static Item snow;
    public static void load() {
        snow = new Item("snow", Color.valueOf("ffffff")) {{
            hardness = 1;
            cost = 1f;
            alwaysUnlocked = true;
            lowPriority = true;
        }};
    }
}