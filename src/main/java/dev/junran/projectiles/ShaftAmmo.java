package dev.junran.projectiles;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import dev.junran.gunworkshop.SpearLoading;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** SBW stores chambered ammunition as a count. Keep the original recovered shaft alongside that count. */
public final class ShaftAmmo {
    private static final String CHAMBER="WorkshopLoadedShaft";
    private static final String WEAR="WorkshopShaftWear";
    private static final String MAX="WorkshopShaftMaximumWear";
    private ShaftAmmo(){}
    public static boolean weapon(GunData gun){return BowShaftRules.bocek(gun.stack)||gun.stack.is(SpearLoading.SINGLE_SHAFT);}
    public static ItemStack recoverable(GunData gun,Entity shooter){
        if(!(shooter instanceof ServerPlayer p)||p.isCreative()||!weapon(gun)||gun.get(GunProp.PROJECTILE_AMOUNT)!=1
                ||gun.ammo.get()!=1||gun.primaryAmmoCostPerShoot()!=1)return ItemStack.EMPTY;
        var saved=loaded(gun,p);
        return gun.selectedAmmoConsumer().isAmmoItem(saved)?saved:ItemStack.EMPTY;
    }
    public static ItemStack loaded(GunData gun,ServerPlayer player){
        var n=gun.stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        return n.contains(CHAMBER)?ItemStack.parseOptional(player.registryAccess(),n.getCompound(CHAMBER)):ItemStack.EMPTY;
    }
    public static void clear(GunData gun){
        if(weapon(gun)&&gun.stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).contains(CHAMBER))
            CustomData.update(DataComponents.CUSTOM_DATA,gun.stack,n->n.remove(CHAMBER));
    }
    public static List<ItemStack> snapshot(GunData gun,Entity holder,int count){
        if(count!=1||gun.ammo.get()!=0||!weapon(gun)||!(holder instanceof ServerPlayer p)
                ||gun.hasInfiniteBackupAmmo(p)||gun.selectedAmmoConsumer().getLoadAmount()!=1)return List.of();
        var out=new ArrayList<ItemStack>();
        var inv=p.getInventory();var consumer=gun.selectedAmmoConsumer();
        for(int i=0;i<inv.getContainerSize();i++){
            var s=inv.getItem(i);if(!s.isEmpty()&&consumer.isAmmoItem(s))out.add(s.copy());
        }
        return out;
    }
    public static void settled(GunData gun,Entity holder,List<ItemStack> before){
        if(!weapon(gun)||gun.ammo.get()!=0)return;
        clear(gun);
        if(before.isEmpty()||!(holder instanceof ServerPlayer p))return;
        var inv=p.getInventory();ItemStack loss=ItemStack.EMPTY;
        for(int i=0;i<before.size();i++){
            var old=before.get(i);boolean seen=false;
            for(int j=0;j<i;j++)if(ItemStack.isSameItemSameComponents(old,before.get(j))){seen=true;break;}
            if(seen)continue;
            int n=0;for(var item:before)if(ItemStack.isSameItemSameComponents(old,item))n+=item.getCount();
            for(int j=0;j<inv.getContainerSize();j++){
                var item=inv.getItem(j);if(ItemStack.isSameItemSameComponents(old,item))n-=item.getCount();
            }
            if(n!=0){
                if(n!=1||!loss.isEmpty())return;
                loss=old.copyWithCount(1);
            }
        }
        if(!loss.isEmpty()){
            var tag=(CompoundTag)loss.save(p.registryAccess());
            CustomData.update(DataComponents.CUSTOM_DATA,gun.stack,n->n.put(CHAMBER,tag));
        }
    }
    public static boolean withdraw(GunData gun,Entity holder,int count){
        if(!weapon(gun)||!(holder instanceof ServerPlayer p))return false;
        var item=loaded(gun,p);clear(gun);
        if(count!=1||item.isEmpty()||!gun.selectedAmmoConsumer().isAmmoItem(item))return false;
        p.getInventory().placeItemBackInInventory(item);
        return true;
    }
    static ItemStack wear(ItemStack shaft,int max,int cost){
        if(shaft.isEmpty()||max<=0)return ItemStack.EMPTY;
        int spent=Math.clamp(shaft.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe().getInt(WEAR),0,max)+cost;
        if(spent>=max)return ItemStack.EMPTY;
        var result=shaft.copyWithCount(1);
        CustomData.update(DataComponents.CUSTOM_DATA,result,n->{n.putInt(WEAR,spent);n.putInt(MAX,max);});
        return result;
    }
    public static void tooltip(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event){
        var tag=event.getItemStack().getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        if(tag.contains(MAX)){
            int max=tag.getInt(MAX),remaining=Math.max(0,max-tag.getInt(WEAR));
            event.getToolTip().add(net.minecraft.network.chat.Component.translatable("junran_gun_workshop.shaft.wear",remaining,max)
                    .withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }
}
