package com.apocalypse.mod;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import java.util.EnumMap;
import java.util.Map;

public final class ApocalypseItems {
    private static final Map<GemId, GemItem> GEMS = new EnumMap<>(GemId.class);
    private ApocalypseItems() {}

    public static void register() {
        for (GemId id : GemId.values()) {
            Identifier itemId = Identifier.fromNamespaceAndPath(ApocalypseMod.MOD_ID, id.id());
            ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, itemId);
            Item.Properties properties = new Item.Properties()
                    .setId(itemKey)
                    .stacksTo(1)
                    .rarity(Rarity.EPIC);
            GemItem item = new GemItem(id, properties);
            Registry.register(BuiltInRegistries.ITEM, itemId, item);
            GEMS.put(id, item);
        }
    }

    public static GemItem get(GemId id) {
        return GEMS.get(id);
    }
}
