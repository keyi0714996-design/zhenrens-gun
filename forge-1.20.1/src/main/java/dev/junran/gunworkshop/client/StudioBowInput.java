package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.FireModeInfo;
import dev.junran.projectiles.BowShaftRules;
import dev.junran.projectiles.BowBallistics;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import dev.junran.gunworkshop.StudioBowSignal;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;

public final class StudioBowInput {
  private StudioBowInput(){}
  private static Item held; private static int slot=-1;private static net.minecraft.client.multiplayer.ClientLevel world;
  private static int drawSlot=-1;
  private static int stop=10;
  public static void register(){
    MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGHEST,StudioBowInput::scroll);
    MinecraftForge.EVENT_BUS.addListener((ClientTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
    var mc=Minecraft.getInstance();if(world!=mc.level){world=mc.level;held=null;slot=-1;drawSlot=-1;stop=10;}if(mc.player==null||mc.getConnection()==null)return;
    var stack=mc.player.getMainHandItem();boolean active=mc.screen==null&&StudioBowSignal.usesTension(stack)&&ClientEventHandler.chargeActive&&ClientEventHandler.holdingFireKey;
    remember(mc.player,stack);
    if(held!=null&&(!active||held!=stack.getItem()||slot!=mc.player.getInventory().selected)){PacketDistributor.sendToServer(new StudioBowSignal.Pull(false));held=null;slot=-1;}
    if(active&&held==null){PacketDistributor.sendToServer(new StudioBowSignal.Pull(true));held=stack.getItem();slot=mc.player.getInventory().selected;
      if(BowShaftRules.bocek(stack)&&stop!=10)PacketDistributor.sendToServer(new StudioBowSignal.Stop(stop));}
  });}
  private static void scroll(InputEvent.MouseScrollingEvent e){
    var mc=Minecraft.getInstance();
    if(mc.player==null||mc.player.isSpectator()||mc.screen!=null)return;
    // SBW may cancel the vanilla RMB press before the key mapping changes.
    boolean right=e.isRightDown()||org.lwjgl.glfw.GLFW.glfwGetMouseButton(mc.getWindow().getWindow(),
            org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_RIGHT)==org.lwjgl.glfw.GLFW.GLFW_PRESS;
    if(!right)return;
    var stack=mc.player.getMainHandItem();
    if(!BowShaftRules.bocek(stack)||e.getScrollDelta()==0)return;
    remember(mc.player,stack);
    stop=net.minecraft.util.Mth.clamp(stop+(e.getScrollDelta()>0?1:-1),5,10);
    var data=GunData.from(stack);
    applyStop(mc.player,data,data.selectedFireModeInfo());
    if(mc.getConnection()!=null&&ClientEventHandler.chargeActive)PacketDistributor.sendToServer(new StudioBowSignal.Stop(stop));
    mc.player.displayClientMessage(net.minecraft.network.chat.Component.translatable("junran_gun_workshop.bow.draw",stop*10),true);
    e.setCanceled(true);
  }
  public static double release(double progress){
    var player=Minecraft.getInstance().player;
    if(player==null||!BowShaftRules.bocek(player.getMainHandItem()))return progress;
    remember(player,player.getMainHandItem());
    return BowBallistics.progress(progress,stop);
  }
  private static void remember(Player player,ItemStack stack){
    int current=BowShaftRules.bocek(stack)?player.getInventory().selected:-1;
    if(current!=drawSlot){drawSlot=current;stop=10;}
  }
  public static void applyStop(Player p,GunData gun,FireModeInfo mode){
    if(!BowShaftRules.bocek(gun.stack)||!ClientEventHandler.chargeActive||!ClientEventHandler.holdingFireKey)return;
    remember(p,gun.stack);
    var cfg=mode.chargeConfig();
    if(cfg==null)return;
    double raw=(double)ClientEventHandler.holdingFireKeyTicks/cfg.getEffectiveDuration();
    ClientEventHandler.chargeProgress=BowBallistics.progress(raw,stop);
    ClientEventHandler.chargePower=cfg.powerForProgress(ClientEventHandler.chargeProgress);
  }
  public static float progress(LivingEntity actor,ItemStack stack,GunData data,float partial){
    if(actor.getMainHandItem()!=stack)return -1;
    if(actor!=Minecraft.getInstance().player){var info=data.selectedFireModeInfo().chargeConfig();return info==null?-1:StudioBowSignal.remote(actor,stack,partial,info.getEffectiveDuration());}
    if(!ClientEventHandler.chargeActive||!ClientEventHandler.holdingFireKey||Minecraft.getInstance().screen!=null)return -1;
    double t=ClientEventHandler.chargeProgress;return Double.isFinite(t)?(float)net.minecraft.util.Mth.clamp(t,0,1):-1;
  }
}
