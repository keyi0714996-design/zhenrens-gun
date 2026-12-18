package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.*;
import dev.junran.projectiles.client.ParkourBridge;
import net.minecraft.client.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.settings.*;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import org.lwjgl.glfw.GLFW;
import org.joml.Vector3f;

public final class DualPistolView {
    private static final KeyMapping MODE=new KeyMapping("key.junran.dual",KeyConflictContext.IN_GAME,KeyModifier.SHIFT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,"key.categories.junran_gun_workshop");
    private static final KeyMapping CARRY=new KeyMapping("key.junran.dualcarry",KeyConflictContext.IN_GAME,KeyModifier.ALT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,"key.categories.junran_gun_workshop");
    private static boolean focus,trigger;private static int inputSlot=-1;private static float hi,prevHi,zoom,prevZoom,run,prevRun;private static Player owner;private static int ticks;
    private static final net.minecraft.world.item.Item[] drawn=new net.minecraft.world.item.Item[2];
    private static final int[] since=new int[2];
    private static boolean sharedCamera;
    static boolean usesSharedCamera(){return sharedCamera;}
    private static Player switchOwner;private static int switchSlot,ackDeadline;private static boolean requestedMode;
    private static boolean linked(Player p){boolean synced=DualPistols.linked(p);
        if(p!=switchOwner)return synced;
        if(p.getInventory().selected!=switchSlot||p.tickCount>ackDeadline||synced==requestedMode){switchOwner=null;return synced;}return requestedMode;}
    public static void send(Player p,int action){
        if(ParkourBridge.slideHand(p)!=null&&action!=DualPistols.STOP&&action!=DualPistols.RELEASE&&action!=DualPistols.SLIDE_MAIN)return;
        if(action==DualPistols.SWITCH){requestedMode=!linked(p);switchOwner=p;switchSlot=p.getInventory().selected;ackDeadline=p.tickCount+30;}
        PacketDistributor.sendToServer(new DualPistols.Input(p.getInventory().selected,action));}
    public static void press(Player p,boolean right){if(Minecraft.getInstance().screen!=null)return;
        if(ParkourBridge.slideHand(p)!=null){
            release(true);release(false);
            if(!right&&!ParkourBridge.useLocked(p,InteractionHand.MAIN_HAND))send(p,DualPistols.SLIDE_MAIN);
            return;
        }
        if(right&&linked(p)&&dev.junran.gunworkshop.FastRun.active(p)){release(true);return;}
        dev.junran.projectiles.client.FastRunView.request(p);
        if(DualPistols.raised(p)){send(p,DualPistols.READY);return;}
        if(linked(p)){inputSlot=p.getInventory().selected;if(right){if(!focus){focus=true;send(p,DualPistols.FOCUS);}}else if(!trigger){trigger=true;send(p,DualPistols.TRIGGER);}}else send(p,right?DualPistols.RIGHT:DualPistols.LEFT);}
    public static boolean release(boolean right){boolean held=right?focus:trigger;if(!held)return false;var p=Minecraft.getInstance().player;if(p!=null)send(p,right?DualPistols.RELEASE:DualPistols.STOP);if(right)focus=false;else trigger=false;return true;}
    public static void register(IEventBus bus){MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.entity.player.ItemTooltipEvent e)->{var itemId=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItemStack().getItem());if(itemId.getNamespace().startsWith("ws_")){String key="workshop.description."+itemId.getNamespace()+"."+itemId.getPath();var lang=net.minecraft.locale.Language.getInstance();if(lang.has(key)){var font=net.minecraft.resources.ResourceLocation.tryParse(lang.getOrDefault(key+".font"));var color=java.util.Optional.ofNullable(net.minecraft.network.chat.TextColor.parseColor(lang.getOrDefault(key+".color")));var style=net.minecraft.network.chat.Style.EMPTY;if(font!=null)style=style.withFont(font);if(color.isPresent())style=style.withColor(color.get());e.getToolTip().add(net.minecraft.network.chat.Component.translatable(key).setStyle(style));}}var player=e.getEntity();if(player!=null&&WorkshopAbilities.physical(player)&&e.getItemStack().getItem() instanceof com.atsuishio.superbwarfare.item.ammo.AmmoSupplierItem)e.getToolTip().removeIf(c->c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t&&t.getKey().equals("des.superbwarfare.ammo_supplier"));});bus.addListener((RegisterKeyMappingsEvent e)->{e.register(MODE);e.register(CARRY);});
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;var mc=Minecraft.getInstance();var p=mc.player;boolean active=DualPistols.paired(p);
            while(MODE.consumeClick())if(active&&mc.screen==null)send(p,DualPistols.SWITCH);
            while(CARRY.consumeClick())if(mc.screen==null){
                if(active)send(p,DualPistols.CARRY);
                else if(CompactCarry.eligible(p))PacketDistributor.sendToServer(new CompactCarry.Toggle(p.getInventory().selected));
            }
            if(!active||mc.screen!=null||mc.options.hideGui||!com.atsuishio.superbwarfare.config.client.DisplayConfig.AMMO_HUD.get()||p.isSpectator())((PairHudScope)(Object)com.atsuishio.superbwarfare.client.overlay.ammo.AmmoBarHud.INSTANCE).workshop$closeLeft();
            if(!active||ParkourBridge.slideHand(p)!=null||mc.screen!=null||!mc.isWindowActive()||inputSlot!=p.getInventory().selected||!linked(p)||(p.isSprinting()&&!dev.junran.gunworkshop.FastRun.active(p))){release(true);release(false);}
            if(!active){if(owner!=null)PairMagazineDrop.clear();owner=null;focus=false;return;} if(owner!=p){owner=p;hi=prevHi=DualPistols.raised(p)?1:0;zoom=prevZoom=0;run=prevRun=0;java.util.Arrays.fill(drawn,null);}
            for(var h:InteractionHand.values()){int i=h.ordinal();var item=p.getItemInHand(h).getItem();if(drawn[i]!=item){drawn[i]=item;since[i]=p.tickCount;}}
            if(++ticks%4==0){if(focus)send(p,DualPistols.FOCUS);if(trigger)send(p,DualPistols.HELD);}
            prevHi=hi;hi=Mth.approach(hi,DualPistols.raised(p)?1:0,.18f);prevZoom=zoom;zoom=Mth.approach(zoom,focus?1:0,.2f);
            prevRun=run;run=ParkourBridge.slideRig(p)?0:dev.junran.projectiles.client.FastRunView.pistolCarry(p,run,true);
        });
    }
    // Own one camera pass rather than depending on which vanilla/other mod hand event survives.
    public static boolean draw(net.minecraft.client.player.LocalPlayer p,float t,com.mojang.blaze3d.vertex.PoseStack pose,
                              net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,int light){
            var mc=Minecraft.getInstance();
            if(!DualPistols.paired(p)||mc.getCameraEntity()!=p||mc.screen instanceof com.atsuishio.superbwarfare.client.screens.WeaponEditScreen)return false;
            // The hands share a camera rotation. Applying it inside the left-hand
            // mirror reverses yaw and makes the two models converge on turns.
            boolean previous=sharedCamera;
            pose.pushPose();
            try{
                PointingReticle.pose(pose,p.getMainHandItem());
                sharedCamera=true;
                drawHands(p,t,pose,buffers,light);
                return true;
            }finally{
                sharedCamera=previous;
                pose.popPose();
            }
    }
    private static void drawHands(net.minecraft.client.player.LocalPlayer p,float t,com.mojang.blaze3d.vertex.PoseStack pose,
                                  net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,int light){
            float close=Mth.lerp(t,prevZoom,zoom),carry=Mth.lerp(t,prevHi,hi),runPhase=Mth.lerp(t,prevRun,run);
            if(!ParkourBridge.slideRig(p))carry=Math.max(carry,runPhase*runPhase*(3-2*runPhase));
            for(boolean right:new boolean[]{false,true}){int sign=right?1:-1;var hand=DualPistols.side(p,right);long shot=WorkshopShot.time(p.getItemInHand(hand));float age=shot==Long.MIN_VALUE?99:(p.level().getGameTime()-shot)+t;
                if(PairReload.parked(p,p.getItemInHand(hand)))continue;
                float kick=age>=0&&age<3?(float)Math.sin((age+.3)*Math.PI/3.3):0;float raised=(float)Mth.smoothstep(Mth.clamp(carry+(right?0:.055f)*(float)Math.sin(Math.PI*carry),0,1));
                float reload=PairMotion.phase(p,hand,t),down=PairMotion.viewDown(reload),offer=PairMotion.wrist(reload);
                float prep=PairMotion.window(reload,0,.046f,.046f,.091f);
                float action=PairMotion.window(reload,0,.09f,.86f,1);
                float retain=BoxMagazine.enabled(p)?1:0;
                float beltArc=PairMotion.window(reload,.13f,.35f,.73f,.96f);
                float revolver=com.atsuishio.superbwarfare.data.gun.GunData.from(p.getItemInHand(hand)).reloading()&&p.getItemInHand(hand).is(RoundLoading.REVOLVERS)?1:0;
                float aim=close*(1-action)*(1-carry);raised*=1-action;
                float drawAge=p.tickCount-since[hand.ordinal()]+t-(hand==InteractionHand.MAIN_HAND?0:.8f);
                float enter=(1-DualPistols.ease(drawAge,0,7.5f))*(1-action)*(1-carry),catchUp=PairMotion.window(drawAge,3,6,6,12)*(1-action)*(1-carry);
                float stow=PairReload.transfer(p,p.getItemInHand(hand),t);
                pose.pushPose();try{
                    StudioLean.hands(pose,t,0);
                    if(GunHandling.classify(p.getItemInHand(hand))==GunHandling.COMPACT){
                        pose.translate(sign*(.045f-.018f*aim),-.034f,-.065f);
                        pose.scale(.88f,.88f,.88f);
                    }
                    if(stow>=0){pose.translate(sign*.16f*stow,-.96f*stow,.12f*stow);pose.mulPose(Axis.XP.rotationDegrees(-36f*stow));pose.mulPose(Axis.ZP.rotationDegrees(sign*13f*stow));}
                    pose.translate(sign*(.096-.052*aim+.055*raised+.04*down+.036*offer+.065*beltArc+.028*prep-.14*revolver+.037*enter),-.075+.102*aim-.08*raised-.68*down+.112*offer-.065*beltArc-.018*prep-.08*revolver-.43*enter+.022*catchUp,.025*kick-.095*offer+.035*beltArc+.06*enter);
                    pose.translate(sign*.24,-.32,-.52);pose.scale(.94f+.035f*aim,.94f+.035f*aim,.94f+.035f*aim);pose.mulPose(Axis.XP.rotationDegrees(1.5f*aim+65*raised+4*kick+9*offer-10*prep+34*enter-5*catchUp));pose.mulPose(Axis.YP.rotationDegrees(sign*(1.5f*aim+6*offer)));pose.mulPose(Axis.ZP.rotationDegrees(sign*(8+10*aim+3*raised-(28-7*retain)*offer+12*beltArc+14*revolver+7*prep)));pose.translate(-sign*.24,.32,.52);
                    ShieldFirstPerson.gun(p,hand==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND,pose,buffers,light,t,new Vector3f());
                    // Native optics also reuse the hand buffers. Finish the mirrored
                    // hand before starting the other hand's attachment pass.
                    if(!right)buffers.endBatch();
                }finally{pose.popPose();}}
            buffers.endBatch();
    }
}
