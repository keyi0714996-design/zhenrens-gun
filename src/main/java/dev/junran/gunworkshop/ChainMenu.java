package dev.junran.gunworkshop;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.flag.FeatureFlags;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ChainMenu extends AbstractContainerMenu {
    public static final DeferredRegister<MenuType<?>> MENUS=DeferredRegister.create(Registries.MENU,"junran_gun_workshop");
    public static final java.util.function.Supplier<MenuType<ChainMenu>> TYPE=MENUS.register("chain",()->new MenuType<>(ChainMenu::new,FeatureFlags.DEFAULT_FLAGS));
    private final ItemStack owner;
    private final int source;

    public static void open(ServerPlayer player,InteractionHand hand){
        int slot=hand==InteractionHand.OFF_HAND?40:player.getInventory().selected;
        player.openMenu(new SimpleMenuProvider((id,inv,p)->new ChainMenu(id,inv,slot),Component.translatable("item.junran_gun_workshop.revolver_chain")));
    }

    public ChainMenu(int id,Inventory inventory){this(id,inventory,-1);}
    private ChainMenu(int id,Inventory inventory,int source){
        super(TYPE.get(),id);
        this.source=source;
        owner=source<0?ItemStack.EMPTY:inventory.getItem(source);
        var cells=new SimpleContainer(6);
        if(source>=0){
            var held=AmmoStrip.contents(owner);
            for(int i=0;i<6;i++)cells.setItem(i,held.get(i));
            cells.addListener(container->{
                if(inventory.getItem(source)!=owner)return;
                var entries=new java.util.ArrayList<ItemStack>(6);
                for(int i=0;i<6;i++)entries.add(container.getItem(i).copy());
                MagazineContents.store(owner,entries);inventory.setChanged();
            });
        }
        for(int i=0;i<6;i++)addSlot(new Slot(cells,i,34+18*i,28){
            @Override public boolean mayPlace(ItemStack stack){return AmmoStrip.compatible(stack);}
            @Override public int getMaxStackSize(){return 1;}
        });
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)addSlot(new Slot(inventory,9+row*9+col,8+col*18,74+row*18));
        for(int col=0;col<9;col++)addSlot(new Slot(inventory,col,8+col*18,132));
    }

    @Override public boolean stillValid(Player player){
        return source<0 || player.isAlive() && player.getInventory().getItem(source)==owner;
    }

    @Override public void clicked(int slot,int button,ClickType action,Player player){
        if(!stillValid(player))return;
        if(source>=0 && (slot>=0 && slot<slots.size() && getSlot(slot).getItem()==owner
                || action==ClickType.SWAP && button==source))return;
        super.clicked(slot,button,action,player);
    }

    @Override public ItemStack quickMoveStack(Player player,int index){
        var slot=getSlot(index);
        var stack=slot.getItem();
        if(stack.isEmpty() || stack==owner)return ItemStack.EMPTY;
        var original=stack.copy();
        boolean moved=index<6?moveItemStackTo(stack,6,slots.size(),true)
                :AmmoStrip.compatible(stack) && moveItemStackTo(stack,0,6,false);
        if(!moved)return ItemStack.EMPTY;
        if(stack.isEmpty())slot.setByPlayer(ItemStack.EMPTY);else slot.setChanged();
        slot.onTake(player,stack);
        return original;
    }
}
