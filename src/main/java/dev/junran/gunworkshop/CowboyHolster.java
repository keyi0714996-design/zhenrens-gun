package dev.junran.gunworkshop;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;

public final class CowboyHolster extends Item {
    public CowboyHolster(){super(new Properties().stacksTo(1));}

    @Override public boolean canFitInsideContainerItems(){return false;}

    @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> lines,TooltipFlag flags){
        var second=pocket(stack,1);if(!second.isEmpty())lines.add(Component.translatable("junran_gun_workshop.holster.contains",second.getHoverName(),second.getCount()));
        var contents=contents(stack);
        if(!contents.isEmpty())lines.add(Component.translatable("junran_gun_workshop.holster.contains",contents.getHoverName(),contents.getCount()));
        lines.add(Component.translatable("junran_gun_workshop.holster.help",
                Component.keybind("key.junran_gun_workshop.holster")));
        lines.add(Component.translatable("junran_gun_workshop.holster.burst",Component.keybind("key.junran_gun_workshop.holster")));
        lines.add(Component.translatable("junran_gun_workshop.holster.draw_only",Component.keybind("key.junran_gun_workshop.holster")));
    }

    public static ItemStack contents(ItemStack belt){
        return pocket(belt,0);
    }

    public static boolean doubleBelt(ItemStack s){return s.is(GunWorkshop.DOUBLE_BELT.get());}
    public static ItemStack pocket(ItemStack belt,int index){var pockets=net.minecraft.core.NonNullList.withSize(2,ItemStack.EMPTY);belt.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY).copyInto(pockets);return pockets.get(index);}
    public static ItemStack belt(net.minecraft.world.entity.LivingEntity p){return ModList.get().isLoaded("curios")?Equipped.belt(p):ItemStack.EMPTY;}
    public static boolean hasPocket(net.minecraft.world.entity.player.Player p){var s=belt(p);return !s.isEmpty()&&(pocket(s,0).isEmpty()||doubleBelt(s)&&pocket(s,1).isEmpty());}
    public static boolean wornBy(net.minecraft.world.entity.LivingEntity actor) {
        return ModList.get().isLoaded("curios") && Equipped.inBelt(actor);
    }

    public static boolean accepts(ItemStack stack){
        return stack.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem && GunHandling.classify(stack)==GunHandling.SIDEARM;
    }

    public static void exchange(ServerPlayer p){exchange(p,false);}
    static void exchange(ServerPlayer p,boolean drawOnly){
        if(!ModList.get().isLoaded("curios") || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.containerMenu!=p.inventoryMenu)return;
        Equipped.exchange(p,drawOnly);
    }

    // Isolate the optional API so the rest of the workshop also runs without it.
    private static final class Equipped {
        static boolean inBelt(net.minecraft.world.entity.LivingEntity actor) {
            return !belt(actor).isEmpty();
        }
        static ItemStack belt(net.minecraft.world.entity.LivingEntity actor){
            var belt = CuriosApi.getCuriosInventory(actor).flatMap(inv -> inv.getStacksHandler("belt"));
            if (belt.isEmpty()) return ItemStack.EMPTY;
            var slots = belt.get().getStacks();
            for (int i = 0; i < slots.getSlots(); i++) {
                if (slots.getStackInSlot(i).getItem() instanceof CowboyHolster) return slots.getStackInSlot(i);
            }
            return ItemStack.EMPTY;
        }

        static void exchange(ServerPlayer player,boolean drawOnly){
            var handler=CuriosApi.getCuriosInventory(player).flatMap(inv->inv.getStacksHandler("belt"));
            if(handler.isEmpty())return;
            var slots=handler.get().getStacks();
            for(int i=0;i<slots.getSlots();i++){
                var worn=slots.getStackInSlot(i);
                if(!(worn.getItem() instanceof CowboyHolster))continue;
                if(PairReload.turning(player))return;
                if(doubleBelt(worn)){
                    var main=player.getMainHandItem();var off=player.getOffhandItem();var first=pocket(worn,0);var second=pocket(worn,1);
                    if(main.getItem() instanceof CowboyHolster || off.getItem() instanceof CowboyHolster)return;
                    boolean draw=accepts(first)||accepts(second);
                    if(drawOnly&&!draw || !draw&&!accepts(main)&&!accepts(off))return;
                    boolean x=draw?accepts(first):accepts(main),y=draw?accepts(second):accepts(off);
                    // A non-gun temporarily swapped into a pouch is restored on reholstering.
                    var replacement=worn.copy();replacement.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(List.of(x?main:first,y?off:second)));slots.setStackInSlot(i,replacement);
                    if(x)player.setItemInHand(InteractionHand.MAIN_HAND,first);if(y)player.setItemInHand(InteractionHand.OFF_HAND,second);player.inventoryMenu.broadcastChanges();
                    if(drawOnly)CowboyDraw.showDraw(player);else if(draw&&x)CowboyDraw.start(player);else CowboyDraw.stop(player);return;
                }
                var hand=player.getMainHandItem();
                if(hand.getItem() instanceof CowboyHolster)return;
                var stored=contents(worn);
                boolean draw=accepts(stored);
                if(drawOnly && !draw)continue;
                if(!draw && !accepts(hand) && !(hand.isEmpty() && !stored.isEmpty())){
                    player.displayClientMessage(Component.translatable("junran_gun_workshop.holster.load"),true);
                    return;
                }
                var replacement=worn.copy();
                replacement.set(DataComponents.CONTAINER,hand.isEmpty()?ItemContainerContents.EMPTY:ItemContainerContents.fromItems(List.of(hand)));
                slots.setStackInSlot(i,replacement);
                player.setItemInHand(InteractionHand.MAIN_HAND,stored);
                player.inventoryMenu.broadcastChanges();
                if(drawOnly)CowboyDraw.showDraw(player);
                else if(draw)CowboyDraw.start(player);
                else CowboyDraw.stop(player);
                return;
            }
        }
    }
}
