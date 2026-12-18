package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.init.ModKeyMappings;
import dev.junran.projectiles.FieldLine;
import net.minecraft.client.Minecraft;
import net.minecraft.Util;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;
import org.lwjgl.glfw.GLFW;

final class ReelInput {
    private static final int HOLD_MS=230;
    private static long pressed=-1, pendingUntil;
    private static int slot=-1;
    private static boolean swallowRelease,jumping;

    static void register(){
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST,(InputEvent.MouseButton.Pre e)->{
            if(ModKeyMappings.FIRE.matchesMouse(e.getButton()) && button(e.getAction()))e.setCanceled(true);
        });
        MinecraftForge.EVENT_BUS.addListener((ClientTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            var mc=Minecraft.getInstance();
            boolean jump=mc.options.keyJump.isDown() && !jumping && mc.screen==null && mc.player!=null;
            boolean riding=mc.player!=null && mc.player.getVehicle() instanceof dev.junran.projectiles.CableRider;
            if(jump && riding)send(FieldLine.Control.JUMP);
            if(mc.player==null || mc.screen!=null || mc.player.getInventory().selected!=slot
                  || !FieldLine.blackSelected(dev.junran.gunworkshop.GunHandling.heldStack(mc.player)) || FieldLine.lineMode(dev.junran.gunworkshop.GunHandling.heldStack(mc.player))){
                if(pressed>=0 && mc.player!=null)send(FieldLine.Control.RELEASE);
                pressed=-1;pendingUntil=0;swallowRelease=false;
            }else{
                if(FieldLine.latched(dev.junran.gunworkshop.GunHandling.heldStack(mc.player)))pendingUntil=0;
                if(jump && !riding)send(FieldLine.Control.JUMP);
            }
            jumping=mc.options.keyJump.isDown();
        });
    }
    private static void send(int action){PacketDistributor.sendToServer(new FieldLine.Control(action));}
    private static boolean button(int action){
        var mc=Minecraft.getInstance();
        if(action==GLFW.GLFW_RELEASE){
            if(swallowRelease){swallowRelease=false;return true;}
            if(pressed>=0 && mc.player!=null && Util.getMillis()-pressed>=HOLD_MS
                    && !dev.junran.projectiles.BowShaftRules.bocek(dev.junran.gunworkshop.GunHandling.heldStack(mc.player))){
                send(FieldLine.Control.RELEASE);pendingUntil=0;
            }
            pressed=-1;return false;
        }
        if(action!=GLFW.GLFW_PRESS || mc.player==null || mc.screen!=null)return false;
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(mc.player);
        if(!FieldLine.blackSelected(stack) || FieldLine.lineMode(stack))return false;
        long now=Util.getMillis();slot=mc.player.getInventory().selected;
        if(FieldLine.latched(stack) || now<pendingUntil){
            send(FieldLine.Control.RELEASE);swallowRelease=true;pressed=-1;pendingUntil=0;return true;
        }
        send(FieldLine.Control.PRESS);pressed=now;
        if(GunData.from(stack).ammo.get()>0 && !GunData.from(stack).reloading())pendingUntil=now+550;
        return false;
    }
}
