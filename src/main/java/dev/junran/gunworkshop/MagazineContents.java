package dev.junran.gunworkshop;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.ItemContainerContents;

/** Shared item storage and vanilla arrow selection order for ammunition carriers. */
public final class MagazineContents {
    private MagazineContents() {}

    public static ItemStack firstCarried(Player player, Predicate<ItemStack> matches) {
        var held = ProjectileWeaponItem.getHeldProjectile(player, matches);
        if (!held.isEmpty()) return held;
        var inventory = player.getInventory();
        for (int slot=0; slot<inventory.getContainerSize(); slot++) {
            var candidate=inventory.getItem(slot);
            if (matches.test(candidate)) return candidate;
        }
        return ItemStack.EMPTY;
    }

    public static net.minecraft.core.NonNullList<ItemStack> positions(ItemStack magazine) {
        var slots=net.minecraft.core.NonNullList.withSize(AmmoStrip.CAPACITY,ItemStack.EMPTY);
        magazine.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY).copyInto(slots);
        // 0.4.44 stored all rounds as one counted stack in the first slot.
        if(slots.get(0).getCount()>1) {
            var legacy=slots.get(0);
            for(int i=0;i<Math.min(legacy.getCount(),slots.size());i++) slots.set(i,legacy.copyWithCount(1));
        }
        return slots;
    }

    public static int mask(List<ItemStack> slots) {
        int mask=0;
        for(int i=0;i<slots.size();i++)if(!slots.get(i).isEmpty())mask|=1<<i;
        return mask;
    }

    public static int fill(ItemStack magazine,ItemStack supply,int capacity) {
        var slots=positions(magazine);
        int added=0;
        for(int i=0;i<Math.min(capacity,slots.size()) && !supply.isEmpty();i++){
            if(!slots.get(i).isEmpty())continue;
            slots.set(i,supply.split(1));
            added++;
        }
        if(added>0)store(magazine,slots);
        return added;
    }

    public static void store(ItemStack magazine,List<ItemStack> slots) {
        magazine.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(slots));
    }
}
