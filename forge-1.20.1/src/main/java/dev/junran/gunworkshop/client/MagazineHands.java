package dev.junran.gunworkshop.client;
import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import dev.junran.gunworkshop.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.gui.screens.inventory.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.client.event.*;
import dev.junran.forge.PacketDistributor;

public final class MagazineHands {
    private record Frame(int action,long start,ItemStack main,ItemStack off){}
    private static final Map<LivingEntity,Frame> views=new WeakHashMap<>();
    private static InteractionHand hand;private static int age,slot;private static Player owner;private static boolean untilRelease;
    private static final Map<String,String[]> exchangeSounds=new HashMap<>();
    static {try(var in=new java.io.BufferedReader(new java.io.InputStreamReader(Objects.requireNonNull(MagazineHands.class.getResourceAsStream("/magazine-sounds.tsv")),java.nio.charset.StandardCharsets.UTF_8))){
        for(String line;(line=in.readLine())!=null;){var f=line.split("\t");if(f.length==3)exchangeSounds.put(f[0],f);}
    }catch(java.io.IOException e){throw new java.io.UncheckedIOException(e);}}
    private record Cue(Player who,long time,net.minecraft.resources.ResourceLocation id){}
    private static final List<Cue> cues=new ArrayList<>();
    private static void exchangeAudio(Player p,ItemStack gun){var f=exchangeSounds.get(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(gun.getItem()).toString());if(f==null)return;
        cues.removeIf(c->c.who==p);for(int i=1;i<=2;i++)if(!f[i].equals("-"))cues.add(new Cue(p,p.level().getGameTime()+(i==1?4:14),new net.minecraft.resources.ResourceLocation(f[i])));}
    private static void tickAudio(){var w=Minecraft.getInstance().level;cues.removeIf(c->{if(w==null||c.who.level()!=w||c.who.isRemoved())return true;
        if(w.getGameTime()<c.time)return false;w.playLocalSound(c.who.getX(),c.who.getY()+.9,c.who.getZ(),net.minecraft.sounds.SoundEvent.createVariableRangeEvent(c.id),net.minecraft.sounds.SoundSource.PLAYERS,.78f,1,false);return true;});}
    private static int nextVisual=-1900000000;
    public static boolean personal(){var s=Minecraft.getInstance().screen;return s instanceof InventoryScreen||s instanceof CreativeModeInventoryScreen;}
    public static void creativeShow(Player p,Slot slot,ItemStack mag){if(p.isCreative()&&Minecraft.getInstance().screen instanceof CreativeModeInventoryScreen)PacketDistributor.sendToServer(new MagazinePacking.CreativeView(slot.getContainerSlot(),BoxMagazine.cap(mag)));}
    public static int phase(){return age%MagazinePacking.STEP;}
    public static boolean drawFirst(net.minecraft.client.player.LocalPlayer p,float partial,PoseStack pose,MultiBufferSource.BufferSource buffers,int light){
        if(hand==null||p!=owner||!charging(p.getItemInHand(hand))||MagazinePacking.magHand(p)!=hand||Minecraft.getInstance().getCameraEntity()!=p)return false;
        int m=(p.getMainArm()==HumanoidArm.RIGHT?1:-1)*(hand==InteractionHand.MAIN_HAND?1:-1);float press=(float)(.5-.5*Math.cos(2*Math.PI*(phase()+partial)/MagazinePacking.STEP));
        var center=new Vector3f(m*.045f,-.24f,-.66f);var round=new Vector3f(m*(.025f-.073f*(1-press)),-.096f+.062f*(1-press),-.655f);
        palm(p,m,center.x+m*.085f,center.y-.019f,center.z+.035f,pose,buffers,light);
        palm(p,-m,round.x-m*.084f,round.y+.014f,round.z+.055f,pose,buffers,light);
        var render=Minecraft.getInstance().getItemRenderer();pose.pushPose();try{pose.translate(center.x,center.y,center.z);pose.mulPose(Axis.YP.rotationDegrees(m*56));pose.mulPose(Axis.ZP.rotationDegrees(-m*7));pose.scale(.86f,.86f,.86f);render.renderStatic(p.getItemInHand(hand),ItemDisplayContext.GROUND,light,OverlayTexture.NO_OVERLAY,pose,buffers,p.level(),0);}finally{pose.popPose();}
        var loose=p.getItemInHand(MagazinePacking.other(hand));pose.pushPose();try{pose.translate(round.x,round.y,round.z);pose.mulPose(Axis.YP.rotationDegrees(m*62));if(nativeRound(loose)){pose.scale(1.25f,1.25f,1.25f);FoldingChainRenderer.drawRound(pose,buffers,light);}else{pose.scale(.26f,.26f,.26f);render.renderStatic(loose,ItemDisplayContext.GROUND,light,OverlayTexture.NO_OVERLAY,pose,buffers,p.level(),0);}}finally{pose.popPose();}buffers.endBatch();return true;
    }
    private static boolean nativeRound(ItemStack s){return s.is(com.atsuishio.superbwarfare.init.ModItems.HANDGUN_AMMO.get())||s.is(com.atsuishio.superbwarfare.init.ModItems.RIFLE_AMMO.get());}
    private static void palm(net.minecraft.client.player.LocalPlayer p,int side,float x,float y,float z,PoseStack pose,MultiBufferSource buffers,int light){
        var path=new Vector3f(x-side*.41f,y+.42f,z+.03f);float length=path.length();pose.pushPose();try{pose.translate(x,y,z);pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0,1,0),path.normalize()));pose.scale(.68f,length/.67f,.68f);pose.translate(side*.375f,-.68f,0);ShieldFirstPerson.skin(p,side>0?HumanoidArm.RIGHT:HumanoidArm.LEFT,pose,buffers,light);}finally{pose.popPose();}
    }
    public static boolean loosePreview(LivingEntity p,HumanoidArm side){var f=views.get(p);return f!=null&&f.action==1&&!(preview(p,side).getItem() instanceof BoxMagazine);}
    public static boolean charging(ItemStack m){return hand!=null&&owner!=null&&owner.getItemInHand(hand)==m;}
    private static void reset(Player p){if(hand!=null&&owner==p&&Minecraft.getInstance().getConnection()!=null)PacketDistributor.sendToServer(new MagazinePacking.Hold(-1));hand=null;age=0;owner=p;}
    public static void register(){
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGHEST,(InputEvent.InteractionKeyMappingTriggered e)->{var mc=Minecraft.getInstance();if(mc.screen==null&&e.isUseItem()&&(hand!=null||untilRelease||MagazinePacking.magHand(mc.player)!=null)){e.setSwingHand(false);e.setCanceled(true);}});
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;tickAudio();var mc=Minecraft.getInstance();var p=mc.player;boolean down=p!=null&&mc.options.keyUse.isDown();
            if(!down){reset(p);untilRelease=false;return;}if(p!=owner){reset(p);untilRelease=false;}
            var h=MagazinePacking.magHand(p);if(mc.screen!=null||!mc.isWindowActive()||h==null||(hand!=null&&(hand!=h||p.getInventory().selected!=slot))){if(hand!=null){reset(p);untilRelease=true;}return;}
            if(untilRelease)return;var m=p.getItemInHand(h);if(BoxMagazine.count(m)>=BoxMagazine.cap(m)){reset(p);untilRelease=true;return;}
            if(hand==null){hand=h;slot=p.getInventory().selected;age=0;PacketDistributor.sendToServer(new MagazinePacking.Hold(0));}else if(++age%MagazinePacking.STEP==0){PacketDistributor.sendToServer(new MagazinePacking.Hold(age/MagazinePacking.STEP));}
        });
    }
    public static void view(MagazinePacking.View msg){var w=Minecraft.getInstance().level;if(w==null||!(w.getEntity(msg.actor()) instanceof Player p))return;
        if(msg.action()==3||msg.action()==4){if(!WorkshopOptions.VISUAL_MAG.get())return;var body=SpentGun.visual(p,msg.main(),msg.action()==4,WorkshopOptions.VISUAL_MAG_SECONDS.get());body.setId(nextVisual--);w.putNonPlayerEntity(body.getId(),body);return;}
        if(msg.action()==0){views.remove(p);return;}if(msg.action()==2)exchangeAudio(p,msg.main());views.put(p,new Frame(msg.action(),w.getGameTime(),msg.main(),msg.off()));
    }
    public static boolean active(LivingEntity p){var f=views.get(p);if(f==null)return false;long t=p.level().getGameTime()-f.start;if(!p.isAlive()||t<0||(f.action==2?t>=24:t>1800||!p.getMainHandItem().is(f.main.getItem())||!p.getOffhandItem().is(f.off.getItem()))){views.remove(p);return false;}return true;}
    public static ItemStack preview(LivingEntity p,HumanoidArm side){var f=views.get(p);return side==p.getMainArm()?f.main:f.off;}
    public static void pose(LivingEntity p,PlayerModel<?> m,float partial){var f=views.get(p);float t=p.level().getGameTime()-f.start+partial;boolean right=p.getMainArm()==HumanoidArm.RIGHT;
        var fixed=right?m.rightArm:m.leftArm;var moving=right?m.leftArm:m.rightArm;float sign=right?1:-1;
        if(f.action==2){float u=net.minecraft.util.Mth.clamp(t/24f,0,1);float reach=(float)Math.sin(Math.PI*u),seat=(float)Math.sin(Math.PI*net.minecraft.util.Mth.clamp((u-.30f)/.56f,0,1));fixed.setRotation(-.86f-.27f*reach,-sign*.30f,sign*.10f);moving.setRotation(-.49f-.92f*seat,sign*(.12f+.55f*seat),-sign*.16f);}
        else{float stroke=(float)Math.sin(Math.PI*(t%5)/5);boolean mainMag=f.main.getItem() instanceof BoxMagazine;fixed.setRotation(mainMag?-1.12f:-1.35f+.22f*stroke,-sign*.38f,sign*.12f);moving.setRotation(mainMag?-1.35f+.22f*stroke:-1.12f,sign*.38f,-sign*.12f);}m.leftSleeve.copyFrom(m.leftArm);m.rightSleeve.copyFrom(m.rightArm);
    }
}
