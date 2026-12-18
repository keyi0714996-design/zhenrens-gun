package dev.junran.gunworkshop;

import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotAttribute;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.ICuriosMenu;

/** The harness grants one real Curios slot. A loan is always the real stack, never a duplicate. */
public final class ShieldHarness {
    public static final String SLOT="sh32_carrier";
    private static final String LOAN="junran_shield_loan";
    private ShieldHarness(){}
    static void register(){
        NeoForge.EVENT_BUS.addListener((CurioAttributeModifierEvent e)->{
            if(e.getSlotContext().identifier().equals("back") && e.getItemStack().is(BallisticShields.HARNESS.get()))
                e.addModifier(SlotAttribute.getOrCreate(SLOT),new AttributeModifier(e.getId(),1,AttributeModifier.Operation.ADD_VALUE));
        });
        NeoForge.EVENT_BUS.addListener(ShieldHarness::tick);
    }
    public static boolean worn(LivingEntity e){
        return !belt(e).isEmpty();
    }
    private static ItemStack belt(LivingEntity e){
        var back=CuriosApi.getCuriosInventory(e).flatMap(inv->inv.getStacksHandler("back")).orElse(null);
        if(back!=null)for(int i=0;i<back.getSlots();i++){
            var stack=back.getStacks().getStackInSlot(i);
            if(stack.is(BallisticShields.HARNESS.get()))return stack;
        }
        return ItemStack.EMPTY;
    }
    private static void stow(ServerPlayer p){
        if(p.isUsingItem() && p.getUsedItemHand()==InteractionHand.OFF_HAND)p.stopUsingItem();
        p.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
    }
    private static UUID loan(ItemStack s){
        var tag=s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        return tag.hasUUID(LOAN)?tag.getUUID(LOAN):null;
    }
    private static void mark(ItemStack s,UUID key){
        CustomData.update(DataComponents.CUSTOM_DATA,s,t->{if(key==null)t.remove(LOAN);else t.putUUID(LOAN,key);});
    }
    private static void tick(PlayerTickEvent.Post e){
        if(!(e.getEntity() instanceof ServerPlayer p) || !p.isAlive() || p.isSpectator())return;
        var inv=CuriosApi.getCuriosInventory(p).orElse(null);
        if(inv==null)return;
        var belt=belt(p);
        var off=p.getOffhandItem();
        if(belt.isEmpty()){
            if(BallisticShields.isShield(off) && loan(off)!=null)mark(off,null);
            return;
        }
        var holder=inv.getStacksHandler(SLOT).orElse(null);
        if(holder==null || holder.getSlots()<1)return;
        var slots=holder.getStacks();var stored=slots.getStackInSlot(0);
        boolean editing=p.containerMenu instanceof ICuriosMenu;
        boolean canCarry=!WorkshopProne.lowered(p) && BallisticShields.compatible(p.getMainHandItem());
        UUID key=loan(belt);
        // A replaced harness can lose its marker while the real offhand loan survives.
        if(key==null && stored.isEmpty() && BallisticShields.isShield(off) && loan(off)!=null){
            key=loan(off);mark(belt,key);
        }
        if(key!=null && stored.isEmpty()){
            // The vanilla offhand-swap or cursor swap has already moved the loan. Take that
            // exact stack back before issuing another. Never write over the new offhand item.
            if(key.equals(loan(off))){
                if(!editing && canCarry && BallisticShields.isShield(off))return;
                stow(p);
                mark(off,null);slots.setStackInSlot(0,off);
            }else if(key.equals(loan(p.containerMenu.getCarried()))){
                var s=p.containerMenu.getCarried();p.containerMenu.setCarried(ItemStack.EMPTY);mark(s,null);slots.setStackInSlot(0,s);
            }else{
                var bag=p.getInventory();
                for(int i=0;i<bag.items.size();i++)if(key.equals(loan(bag.getItem(i)))){
                    var s=bag.removeItemNoUpdate(i);mark(s,null);slots.setStackInSlot(0,s);break;
                }
                // A broken, dropped, or externally moved shield is never recreated.
            }
            mark(belt,null);
        }else if(key!=null){mark(belt,null);if(key.equals(loan(off)))mark(off,null);}
        else if(!editing && !canCarry && stored.isEmpty() && BallisticShields.isShield(off)){
            // A shield equipped by hand has no loan marker yet.
            stow(p);
            slots.setStackInSlot(0,off);
        }else if(!editing && canCarry && off.isEmpty() && BallisticShields.isShield(stored)){
            UUID serial=UUID.randomUUID();
            slots.setStackInSlot(0,ItemStack.EMPTY);mark(stored,serial);mark(belt,serial);
            p.setItemInHand(InteractionHand.OFF_HAND,stored);
        }else return;
        p.getInventory().setChanged();p.containerMenu.broadcastChanges();
    }
}
