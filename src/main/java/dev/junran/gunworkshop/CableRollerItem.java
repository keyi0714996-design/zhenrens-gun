package dev.junran.gunworkshop;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import java.util.List;

public final class CableRollerItem extends Item {
    public static final int CAPACITY=24000,COST=20;
    public CableRollerItem(){super(new Properties().stacksTo(1));}
    public static IEnergyStorage heldPower(Player player){
        for(var stack:player.getHandSlots())if(stack.is(GunWorkshop.CABLE_ROLLER.get())){
            var power=stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if(power!=null && power.extractEnergy(COST,true)==COST)return power;
        }
        return null;
    }
    private int charge(ItemStack stack){
        var energy=stack.getCapability(Capabilities.EnergyStorage.ITEM);
        return energy==null?0:energy.getEnergyStored();
    }
    @Override public boolean isBarVisible(ItemStack stack){return true;}
    @Override public int getBarWidth(ItemStack stack){return Math.round(13f*charge(stack)/CAPACITY);}
    @Override public int getBarColor(ItemStack stack){return 0x56d4b2;}
    @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> text,TooltipFlag flag){
        text.add(Component.literal(charge(stack)+" / "+CAPACITY+" FE"));
        text.add(Component.translatable("item.junran_gun_workshop.cable_roller.desc"));
    }
    @Override public InteractionResultHolder<ItemStack> use(Level world,Player p,InteractionHand hand){
        var stack=p.getItemInHand(hand);
        if(hand!=InteractionHand.MAIN_HAND || !p.isShiftKeyDown())return InteractionResultHolder.pass(stack);
        var from=p.getOffhandItem().getCapability(Capabilities.EnergyStorage.ITEM);
        var to=stack.getCapability(Capabilities.EnergyStorage.ITEM);
        if(from==null || to==null)return InteractionResultHolder.pass(stack);
        if(!world.isClientSide()){
            int amount=to.receiveEnergy(from.extractEnergy(CAPACITY,true),true);
            if(amount>0)to.receiveEnergy(from.extractEnergy(amount,false),false);
            p.displayClientMessage(Component.literal(charge(stack)+" / "+CAPACITY+" FE"),true);
        }
        return InteractionResultHolder.sidedSuccess(stack,world.isClientSide());
    }
}
