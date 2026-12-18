package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.data.gun.*;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class MagazineUpgrades {
    private MagazineUpgrades(){}
    private static final String SAVED="WorkshopSuspendedMagUpgrade", ACTIVE="WorkshopPhysicalMagazine", CAP="WorkshopSeatedCapacity";
    private static final AttachmentType SLOT=AttachmentType.MAGAZINE;
    public static boolean upgrade(ResourceLocation id){
        if(dev.junran.gunworkshop.bridge.PackBridge.capacityUpgrade(id)
            ||id!=null&&id.getNamespace().equals("superbwarfare")&&(id.getPath().equals("magazine_extend")||id.getPath().equals("magazine_extend_pro")))return true;
        if(id==null||!id.getNamespace().startsWith("ws_"))return false;
        var def=AttachmentDefinition.from(id);
        return def!=null&&def.getAcceptedSlots().contains(SLOT)&&def.getLevel()>0;
    }
    private static net.minecraft.nbt.CompoundTag tag(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();}
    public static int seatedCapacity(ItemStack s){var n=tag(s);return n.getBoolean(ACTIVE)&&!BoxMagazine.missing(s)?n.getInt(CAP):0;}
    static void seat(net.minecraft.nbt.CompoundTag tag,ItemStack mag){tag.putInt(CAP,BoxMagazine.cap(mag));}
    public static void apply(ServerPlayer p,ItemStack s){
        if(!(s.getItem() instanceof GunItem))return;
        var laser=dev.junran.gunworkshop.bridge.PackBridge.laser(s);
        if(laser!=null&&laser.heat()!=null)return; // These parts are radiators, not box capacity upgrades.
        var n=tag(s);boolean on=BoxMagazine.enabled(p);if(!on&&!n.getBoolean(ACTIVE)&&!n.contains(SAVED))return;var g=GunData.from(s);String slot=SLOT.getAttachmentName();
        boolean hide=on&&upgrade(g.attachment.id(SLOT));
        if(!hide && on==n.getBoolean(ACTIVE) && (on||!n.contains(SAVED)))return;
        if(hide){
            var original=g.attachment().get(slot).copy();
            g.attachment.clear(SLOT);
            CustomData.update(DataComponents.CUSTOM_DATA,s,t->t.put(SAVED,original));
        }else if(!on&&n.contains(SAVED)&&!g.attachment().contains(slot)){
            g.attachment().put(slot,n.get(SAVED).copy());
            CustomData.update(DataComponents.CUSTOM_DATA,s,t->t.remove(SAVED));
        }
        CustomData.update(DataComponents.CUSTOM_DATA,s,t->{if(on)t.putBoolean(ACTIVE,true);else t.remove(ACTIVE);});
        g.invalidateProperties();g.cachedBackupAmmo=-1;
        // A legacy counter may hold more than the standard shell. Return only its
        // surplus; an actual seated large magazine keeps its ordered rounds.
        if(hide&&!n.contains("WorkshopInstalledBox")&&BoxMagazine.supports(g)){
            int max=g.get(GunProp.MAGAZINE)+(g.item.hasBulletInBarrel(g)?1:0),extra=g.ammo.get()-max;
            if(extra>0){g.ammo.set(max);var round=RevolverCylinder.model(g.selectedAmmoConsumer());while(extra>0){int k=Math.min(extra,round.getMaxStackSize());p.getInventory().placeItemBackInInventory(round.copyWithCount(k));extra-=k;}}
        }
        g.save();
    }
    static void inventory(ServerPlayer p){for(int i=0;i<p.getInventory().getContainerSize();i++)apply(p,p.getInventory().getItem(i));}
}
