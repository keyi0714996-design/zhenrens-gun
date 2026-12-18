package dev.junran.gunworkshop;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class WorkshopShot {
    public static final TagKey<Item> ANIMATED = TagKey.create(Registries.ITEM,
        ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","animated_third_person"));
    public static final String TIME = "junran_workshop_last_shot";

    private static final TagKey<Item> MECHANISM_CLOCK=TagKey.create(Registries.ITEM,ResourceLocation.parse("junran_gun_workshop:mechanism_shot_clock"));

    static void record(ItemStack stack,long time) {
        if(stack.is(ANIMATED) || stack.is(MECHANISM_CLOCK) || GunHandling.classify(stack).usesCommonPose())
            CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putLong(TIME,time));
    }
    public static long time(ItemStack stack) {
        var custom=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY);
        return custom.contains(TIME) ? custom.copyTag().getLong(TIME) : Long.MIN_VALUE;
    }
}
