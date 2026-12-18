package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.subweapon.SubWeaponRuntime;
import com.atsuishio.superbwarfare.init.ModKeyMappings;
import dev.junran.gunworkshop.RevolverCylinder;
import dev.junran.gunworkshop.RoundLoading;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class CylinderInput {
    private static final KeyMapping TURN=new KeyMapping("key.junran_gun_workshop.cylinder",GLFW.GLFW_KEY_G,"key.categories.junran_gun_workshop");
    private static int ticks,slot;
    private static Item gun;
    private static Item reloadGun;private static boolean boxKey;private static net.minecraft.world.InteractionHand boxHand;private static net.minecraft.world.entity.player.Player reloadOwner;
    private static int reloadSlot,reloadTicks;
    private static net.minecraft.client.player.LocalPlayer pairOwner;
    private static Item pairMain,pairOff;private static int pairSlot,pairTicks;
    public static boolean deferReload(){
        var mc=Minecraft.getInstance();
        if(mc.screen!=null || mc.player==null)return false;
        if(dev.junran.gunworkshop.DualPistols.paired(mc.player)){
            if(pairOwner==null){pairOwner=mc.player;pairMain=pairOwner.getMainHandItem().getItem();pairOff=pairOwner.getOffhandItem().getItem();pairSlot=pairOwner.getInventory().selected;pairTicks=0;}
            return true;
        }
        // Observe the mapped press only. Native inventory and server reload handling still run.
        BridgeInspect.onReloadKey(mc.player);
        var stack=dev.junran.gunworkshop.ShieldReloadPose.gun(mc.player);
        if(stack.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem && !mc.player.isPassenger() && dev.junran.gunworkshop.BoxMagazine.supports(GunData.from(stack))){
            if(!dev.junran.gunworkshop.MagazineReload.enabled(mc.player))return false;
            if(reloadGun==null){boxKey=true;reloadOwner=mc.player;boxHand=stack==mc.player.getMainHandItem()?net.minecraft.world.InteractionHand.MAIN_HAND:net.minecraft.world.InteractionHand.OFF_HAND;reloadGun=stack.getItem();reloadSlot=mc.player.getInventory().selected;reloadTicks=0;}return true;}
        if(!RevolverCylinder.available(mc.player,stack))return false;
        var gun=GunData.from(stack);
        if(!dev.junran.gunworkshop.AmmoStrip.hasSupply(mc.player,gun))return false;
        if(reloadGun==null){boxKey=false;reloadGun=stack.getItem();reloadSlot=mc.player.getInventory().selected;reloadTicks=0;}
        return true;
    }
    private static void reloadTick(Minecraft mc){
        if(reloadGun==null)return;
        if(mc.screen!=null || mc.player==null || !mc.isWindowActive() || mc.player.getInventory().selected!=reloadSlot
                || dev.junran.gunworkshop.ShieldReloadPose.gun(mc.player).getItem()!=reloadGun ||
                (boxKey?(mc.player!=reloadOwner||mc.player.isPassenger()||dev.junran.gunworkshop.DualPistols.paired(mc.player)||mc.player.getItemInHand(boxHand)!=dev.junran.gunworkshop.ShieldReloadPose.gun(mc.player)):!RevolverCylinder.available(mc.player,dev.junran.gunworkshop.ShieldReloadPose.gun(mc.player)))){
            reloadGun=null;reloadOwner=null;return;
        }
        if(ModKeyMappings.RELOAD.isDown()){
            if(++reloadTicks==8){if(boxKey)sendBox(true);else PacketDistributor.sendToServer(new dev.junran.gunworkshop.AmmoStrip.Load(reloadSlot));}
        }else{
            if(reloadTicks<8&&boxKey)sendBox(false);
            else if(reloadTicks<8)com.atsuishio.superbwarfare.tools.MinecraftUtil.sendPacketToServer(com.atsuishio.superbwarfare.network.message.send.ReloadMessage.INSTANCE);
            reloadGun=null;reloadOwner=null;
        }
    }
    private static void sendBox(boolean held){PacketDistributor.sendToServer(new dev.junran.gunworkshop.MagazineReload.Request(reloadSlot,boxHand,net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(reloadGun),held));}
    private CylinderInput(){}
    public static void register(IEventBus bus){
        bus.addListener((RegisterKeyMappingsEvent e)->e.register(TURN));
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,CylinderInput::tick);
    }
    private static void tick(ClientTickEvent e){if(e.phase!=net.minecraftforge.event.TickEvent.Phase.START)return;
        var mc=Minecraft.getInstance();
        if(dev.junran.projectiles.client.ParkourBridge.slideHand(mc.player)!=null||dev.junran.projectiles.client.ParkourBridge.useLocked(mc.player)){
            pairOwner=null;reloadOwner=null;reloadGun=null;gun=null;
            while(TURN.consumeClick()){}
            return;
        }
        if(pairOwner!=null){
            if(mc.player!=pairOwner || mc.screen!=null || !mc.isWindowActive() || !dev.junran.gunworkshop.DualPistols.paired(pairOwner) || pairOwner.getInventory().selected!=pairSlot || pairMain!=pairOwner.getMainHandItem().getItem() || pairOff!=pairOwner.getOffhandItem().getItem())pairOwner=null;
            else if(!ModKeyMappings.RELOAD.isDown()){if(pairTicks<8)DualPistolView.send(pairOwner,dev.junran.gunworkshop.DualPistols.RELOAD_ONE);pairOwner=null;}
            else if(pairTicks<8 && ++pairTicks==8)DualPistolView.send(pairOwner,dev.junran.gunworkshop.DualPistols.RELOAD_BOTH);
        }
        reloadTick(mc);
        boolean pressed=false;
        while(TURN.consumeClick())pressed=true;
        if(mc.screen!=null || mc.player==null || !mc.isWindowActive()){gun=null;return;}
        var player=mc.player;
        var stack=player.getMainHandItem();
        if(gun!=null && (slot!=player.getInventory().selected || gun!=stack.getItem()))gun=null;
        if(!pressed && gun==null)return;
        if(!stack.is(RoundLoading.REVOLVERS) || player.isPassenger() || player.isSpectator()){gun=null;return;}
        if(ModList.get().isLoaded("curios"))CuriosKeys.reserve();
        boolean shared=TURN.same(ModKeyMappings.SUBWEAPON_SWITCH);
        if(!RevolverCylinder.available(player) || (shared && !SubWeaponRuntime.installed(GunData.from(stack),true).isEmpty())){
            gun=null;return;
        }
        if(shared)ModKeyMappings.SUBWEAPON_SWITCH.setDown(false);
        if(pressed && gun==null){
            gun=stack.getItem();slot=player.getInventory().selected;ticks=0;
        }
        if(gun==null)return;
        if(TURN.isDown()){
            if(++ticks>=8 && (ticks-8)%20==0)PacketDistributor.sendToServer(new RevolverCylinder.Turn(slot,RevolverCylinder.HOLD));
        }else{
            PacketDistributor.sendToServer(new RevolverCylinder.Turn(slot,ticks<8?RevolverCylinder.STEP:RevolverCylinder.RELEASE));
            gun=null;
        }
    }
    private static final class CuriosKeys {
        static void reserve(){
            var key=top.theillusivec4.curios.client.KeyRegistry.openCurios;
            if(TURN.same(key))while(key.consumeClick()){}
        }
    }
}
