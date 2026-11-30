package com.apocalypse.mod;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import java.util.EnumMap;
import java.util.Map;

public final class ApocalypseItems {
    private static final Map<GemId, GemItem> GEMS = new EnumMap<>(GemId.class);
    private ApocalypseItems() {}

    public static void register() {
        for (GemId id : GemId.values()) {
            GemItem item = new GemItem(id, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
            Registry.register(BuiltInRegistries.ITEM,
                    ResourceLocation.fromNamespaceAndPath(ApocalypseMod.MOD_ID, id.id()), item);
            GEMS.put(id, item);
        }
    }
    public static GemItem get(GemId id) { return GEMS.get(id); }
}
