package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.CowboyDraw;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class HolsterInput {
    private static final KeyMapping HOLSTER = new KeyMapping(
            "key.junran_gun_workshop.holster", GLFW.GLFW_KEY_Z, "key.categories.junran_gun_workshop");
    private static final int HOLD_TICKS = 8;
    private static LocalPlayer owner;
    private static int slot;
    private static int ticksHeld;
    private static boolean wasDown;

    private HolsterInput() {}

    public static void register(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent event) -> event.register(HOLSTER));
        MinecraftForge.EVENT_BUS.addListener(HolsterInput::tick);
    }

    private static boolean usable(Minecraft mc,LocalPlayer player){return player!=null && player.isAlive() && !player.isSpectator() && !player.isPassenger()
            && mc.isWindowActive() && mc.screen==null && player.containerMenu==player.inventoryMenu;}
    // Capture physical edges; two complete taps between client ticks are two inputs.
    public static void edge(com.mojang.blaze3d.platform.InputConstants.Key key,boolean down){
        var client=Minecraft.getInstance();if(!down && client.player!=null && key.equals(client.options.keyAttack.getKey()) && dev.junran.gunworkshop.CrematorPack.isGun(client.player.getMainHandItem())){
            CrematorFeedback.liftFinger();PacketDistributor.sendToServer(new dev.junran.gunworkshop.CrematorJet.Release(client.player.getInventory().selected));}
        if(!HOLSTER.getKey().equals(key) || down==wasDown)return;
        wasDown=down;var mc=Minecraft.getInstance();var player=mc.player;
        if(!usable(mc,player)){owner=null;return;}
        if(down && dev.junran.gunworkshop.CrematorPack.isGun(player.getMainHandItem())){
            owner=null;PacketDistributor.sendToServer(new dev.junran.gunworkshop.CrematorJet.Ignition(player.getInventory().selected));return;
        }
        if(down){owner=player;slot=player.getInventory().selected;ticksHeld=0;}
        else{if(owner==player && slot==player.getInventory().selected)PacketDistributor.sendToServer(new CowboyDraw.Swap());owner=null;}
    }
    private static void tick(ClientTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        while(HOLSTER.consumeClick()){} // Edges above, not keyboard auto-repeat, drive the action.
        var mc=Minecraft.getInstance();
        if(!usable(mc,mc.player) || owner!=mc.player || owner==null || slot!=owner.getInventory().selected){owner=null;return;}
        if(!HOLSTER.isDown()){owner=null;wasDown=false;return;}
        if(++ticksHeld>=HOLD_TICKS){PacketDistributor.sendToServer(new CowboyDraw.DrawOnly(slot));owner=null;}
    }
}
