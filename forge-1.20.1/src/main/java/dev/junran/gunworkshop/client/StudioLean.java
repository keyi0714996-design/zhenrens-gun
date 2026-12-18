package dev.junran.gunworkshop.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import dev.junran.gunworkshop.TacticalPeek;
import dev.junran.projectiles.client.SharedStamina;
import net.minecraft.world.phys.*;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import dev.junran.forge.PacketDistributor;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.common.MinecraftForge;
import org.lwjgl.glfw.GLFW;

/** Input and local camera presentation; the server resolves the shared pose. */
public final class StudioLean {
  private static final String CATEGORY="key.categories.junran_gun_workshop";
  private static final KeyMapping LEFT=new KeyMapping("key.junran_gun_workshop.peek_left",GLFW.GLFW_KEY_UNKNOWN,CATEGORY);
  private static final KeyMapping RIGHT=new KeyMapping("key.junran_gun_workshop.peek_right",GLFW.GLFW_KEY_UNKNOWN,CATEGORY);
  static boolean tab,left,right,peek;static int sent,heartbeat;
  static boolean allowed(Minecraft m){return m.player!=null&&m.level!=null&&m.screen==null&&m.getCameraEntity()==m.player&&!dev.junran.projectiles.client.ParkourBridge.active(m.player)&&TacticalPeek.allowed(m.player);}
  public static boolean input(Minecraft m,int key,int action,int mods){
    if(key==GLFW.GLFW_KEY_TAB){tab=action!=GLFW.GLFW_RELEASE&&allowed(m);if(!tab){peek=false;}return false;}
    if(key!=GLFW.GLFW_KEY_Q&&key!=GLFW.GLFW_KEY_E)return false;boolean l=key==GLFW.GLFW_KEY_Q;
    if(action==GLFW.GLFW_RELEASE){boolean captured=l?left:right;if(l)left=false;else right=false;return captured;}
    if(l?left:right)return true;if(action!=GLFW.GLFW_PRESS||!tab||!allowed(m)||(mods&(GLFW.GLFW_MOD_ALT|GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SUPER))!=0)return false;
    if(l)left=true;else right=true;peek=true;m.options.keyPlayerList.setDown(false);return true;
  }
  public static void keys(RegisterKeyMappingsEvent e){e.register(LEFT);e.register(RIGHT);}
  /** Apply in camera space, before either hand is mirrored. A raised viewport stays centred. */
  public static void hands(com.mojang.blaze3d.vertex.PoseStack pose,float partial,float guard){
    var mc=Minecraft.getInstance();
    if(mc.player==null||mc.getCameraEntity()!=mc.player||!mc.options.getCameraType().isFirstPerson()
            ||com.atsuishio.superbwarfare.event.ClientEventHandler.isEditing)return;
    float w=TacticalPeek.sample(mc.player,partial);
    if(Math.abs(w)<.001f)return;
    float shift=w*(1-guard);
    pose.translate(.035f*shift,-.022f*Math.abs(shift),0);
    pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-4f*w));
  }
  public static void register(){
    MinecraftForge.EVENT_BUS.addListener((ClientTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
      var m=Minecraft.getInstance();int target=0;
      if(allowed(m)&&m.isWindowActive()){
        target=((tab&&right||RIGHT.isDown())?1:0)-((tab&&left||LEFT.isDown())?1:0);
        if(target!=0&&!SharedStamina.allows(SharedStamina.Action.PEEK))target=0;
        if(peek)m.options.keyPlayerList.setDown(false);
      }else tab=left=right=peek=false;
      if(m.player==null||m.getConnection()==null){sent=heartbeat=0;return;}
      if(target!=sent||(target!=0&&++heartbeat>=8)){
        PacketDistributor.sendToServer(new TacticalPeek.Input(target));sent=target;heartbeat=0;
      }
    });
    MinecraftForge.EVENT_BUS.addListener((ViewportEvent.ComputeCameraAngles e)->{
      var m=Minecraft.getInstance();
      if(m.player!=null&&m.player==e.getCamera().getEntity()&&m.options.getCameraType().isFirstPerson())
        e.setRoll(e.getRoll()-10*TacticalPeek.sample(m.player,(float)e.getPartialTick()));
    });
  }
  public static Vec3 offset(Camera c,float pt){
    var p=Minecraft.getInstance().player;
    return p==null||c.getEntity()!=p?Vec3.ZERO:TacticalPeek.displacement(c.getYRot(),TacticalPeek.sample(p,pt));
  }
}
