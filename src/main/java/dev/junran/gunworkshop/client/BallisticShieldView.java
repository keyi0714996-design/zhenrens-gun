package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.BallisticShields;
import dev.junran.gunworkshop.ShieldReloadPose;
import dev.junran.projectiles.client.ShieldCarry;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.common.NeoForge;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

public final class BallisticShieldView {
    private BallisticShieldView(){}
    // Scoped to one gun draw on the render thread. The reverse-hand renderer mirrors
    // the native right-handed pose, so its authored LEFT hand is still the shield hand.
    private static boolean drawsShieldArm;
    public static boolean enterGun(ItemDisplayContext view,ItemStack gun){
        boolean previous=drawsShieldArm;
        var mc=Minecraft.getInstance();var p=mc.player;
        drawsShieldArm=view.firstPerson() && p!=null && mc.getCameraEntity()==p && mc.options.getCameraType().isFirstPerson()
                && ShieldCarry.pairedShieldHand(p)!=null && ItemStack.isSameItem(gun,ShieldReloadPose.gun(p));
        return previous;
    }
    public static void leaveGun(boolean previous){drawsShieldArm=previous;}
    public static boolean ownsSupportHand(){return drawsShieldArm;}
    public static void register(IEventBus bus){
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,(RenderHandEvent e)->{
            var player=Minecraft.getInstance().player;
            if(player==null||ThrowView.active(player))return;
            if(dev.junran.projectiles.client.ParkourBridge.backCarry(player)
                    && (BallisticShields.isShield(player.getOffhandItem())||BallisticShields.isShield(player.getMainHandItem()))){
                e.setCanceled(true);return;
            }
            var slide=dev.junran.projectiles.client.ParkourBridge.slideHand(player);
            if(slide!=null){if(e.getHand()!=slide)e.setCanceled(true);return;}
            if(BallisticShields.isShield(e.getItemStack()) && !BallisticShields.canRaise(player,e.getHand())){
                e.setCanceled(true);return;
            }
            // A guard is a camera view through one physical port. Submit it in the same
            // hand pass regardless of the carrier; vanilla can omit the off-hand pass.
            var cameraHand=ShieldCarry.pairedShieldHand(player);
            if(cameraHand==null && player.isUsingItem())cameraHand=player.getUsedItemHand();
            if(cameraHand!=null && raised(player,cameraHand,e.getPartialTick())){
                if(e.getHand()==InteractionHand.MAIN_HAND)
                    drawHand(player,cameraHand,e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),e.getPartialTick());
                e.setCanceled(true);return;
            }
            var paired=ShieldCarry.pairedShieldHand(player);
            if(paired!=null){
                if(e.getHand()==InteractionHand.MAIN_HAND)
                    drawHand(player,paired,e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),e.getPartialTick(),true);
                e.setCanceled(true);return;
            }
            if(e.getHand()==InteractionHand.OFF_HAND && dev.junran.gunworkshop.AmmoStrip.moving(player)){e.setCanceled(true);return;}
            if(ShieldCarry.standalone(player)==e.getHand() && ItemStack.isSameItem(e.getItemStack(),player.getItemInHand(e.getHand()))){
                drawHand(player,e.getHand(),e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),e.getPartialTick());e.setCanceled(true);
            }
        });
        if(!BallisticShields.installed())return;
        bus.addListener((FMLClientSetupEvent e)->e.enqueueWork(()->{
            ItemProperties.register(BallisticShields.SH32.get(),ResourceLocation.parse("junran_hd2:raised"),
                    (stack,world,actor,seed)->actor!=null && actor.getUseItem()==stack?1f:0f);
            if(ModList.get().isLoaded("curios"))Back.register();
        }));
    }
    public static boolean raised(LivingEntity p,InteractionHand hand,float partial){
        if(!BallisticShields.canRaise(p,hand))return false;
        var frame=ShieldReloadPose.sample(p,partial);
        if(frame!=null)return frame.viewGuard()>.96f;
        return ShieldCarry.pairedShieldHand(p)==hand?ShieldReloadPose.guard(p,hand,partial)>.96f:p.isUsingItem() && p.getUsedItemHand()==hand;
    }
    private static void drawHand(LivingEntity p,InteractionHand hand,PoseStack pose,MultiBufferSource buffers,int light,float partial){
        drawHand(p,hand,pose,buffers,light,partial,false);
    }
    private static void drawHand(LivingEntity p,InteractionHand hand,PoseStack pose,MultiBufferSource buffers,int light,float partial,boolean drawGun){
        var mc=Minecraft.getInstance();var side=ShieldCarry.arm(p,hand);int sign=side==HumanoidArm.LEFT?-1:1;
        var reload=ShieldReloadPose.sample(p,partial);
        float progress=ShieldCarry.guard(p,hand,partial);
        float fromGuard=progress;
        var sweep=dev.junran.gunworkshop.ShieldBash.motion(p,partial);
        if(reload!=null){
            progress=reload.viewGuard();
            if(sweep==null)fromGuard=progress;
        }
        var turn=new Quaternionf().rotationY(-sign*1.10f).rotateZ(sign*.09f).slerp(new Quaternionf(),fromGuard);
        var g=ShieldCarry.grip().div(16);
        var palm=new Vector3f(sign*.48f,-.43f,-.54f).lerp(new Vector3f(g).sub(ShieldCarry.port().div(16)).add(0,0,-.27f),fromGuard);
        if(ShieldCarry.pairedShieldHand(p)==hand){
            var walk=ShieldReloadPose.stride(p,partial,fromGuard);
            palm.add(-.026f*walk.sway(),-.034f*walk.lift(),-sign*.064f*walk.sway());
            turn.rotateX(-sign*.075f*walk.sway()).rotateZ(.065f*walk.sway());
        }
        if(sweep!=null){
            turn.slerp(new Quaternionf().rotationY(sweep.yaw()).rotateZ(sweep.bank()),sweep.weight());
            var target=sweep.guarded()
                    ?new Vector3f(sweep.lateral()/16,-(sweep.height()+2.2f)/16,-sweep.depth()/16-.075f)
                    :new Vector3f(sign*(.51f-.78f*sweep.across()),-.27f+.13f*sweep.arc(),-.44f-.22f*sweep.arc());
            palm.lerp(target,sweep.weight());
        }else if(reload!=null){
            turn.slerp(new Quaternionf().rotationY(-sign*1.52f).rotateZ(sign*.13f).rotateX(.07f),reload.weight());
            palm.lerp(new Vector3f(sign*.37f,-.425f,-.56f),reload.weight());
        }
        pose.pushPose();
        StudioLean.hands(pose,partial,progress);
        if(drawGun && p instanceof net.minecraft.client.player.LocalPlayer owner)
            palm=ShieldFirstPerson.gun(owner,hand,pose,buffers,light,partial,palm);
        var origin=new Vector3f(g).rotate(turn).negate().add(palm);
        // Translate the one authored shield; reflecting its OBJ would reverse triangle
        // winding and expose the other set of faces on a culled item render layer.
        pose.pushPose();pose.translate(origin.x,origin.y,origin.z);pose.mulPose(turn);
        float size=ShieldCarry.SCALE;pose.scale(size,size,size);
        mc.getItemRenderer().renderStatic(p.getItemInHand(hand),ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,pose,buffers,p.level(),p.getId());
        pose.popPose();
        pose.pushPose();pose.translate(palm.x,palm.y,palm.z);
        if(!p.isInvisible() && p instanceof net.minecraft.client.player.AbstractClientPlayer local){
            // The renderHand model's origin is the shoulder. Pin the centre of the last skin rows
            // inside the grip, leaving its collars visible; the forearm exits toward the near corner.
            var toElbow=new Vector3f(sign*(.40f+.36f*progress),-.61f,.78f).normalize();
            if(sweep!=null&&sweep.guarded())toElbow.lerp(new Vector3f(sign*.32f,-.55f,.68f).sub(palm.x,palm.y,0).normalize(),sweep.weight());
            var back=new Vector3f(0,0,1).rotate(turn);float depth=toElbow.dot(back);
            if(depth<.04f)toElbow.fma(.04f-depth,back).normalize();
            pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0,-1,0),toElbow));
            pose.scale(.79f,1f,.76f);
            float offset=local.getSkin().model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM?5.5f:6f;
            pose.translate(sign*offset/16,-10.35f/16,0);
            ShieldFirstPerson.skin(local,side,pose,buffers,light);
        }
        pose.popPose();
        pose.popPose();
    }
    static void drawFromGrip(LivingEntity p,ItemStack shield,PoseStack pose,MultiBufferSource buffers,int light){
        var g=ShieldCarry.grip().div(-16);pose.translate(g.x,g.y,g.z);
        float size=ShieldCarry.SCALE;pose.scale(size,size,size);
        Minecraft.getInstance().getItemRenderer().renderStatic(shield,ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,pose,buffers,p.level(),p.getId());
    }
    public static boolean drawWorld(LivingEntity p,HumanoidArm side,PoseStack pose,MultiBufferSource buffers,int light){
        var hand=side==p.getMainArm()?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        if(BallisticShields.isShield(p.getItemInHand(hand)) && !BallisticShields.canRaise(p,hand)&&!ThrowView.active(p))return true;
        var held=ShieldCarry.frame(p);
        if(held==null || side!=held.arm() || held.item()!=p.getItemInHand(held.hand()))return false;
        pose.pushPose();var palm=held.palm();pose.translate(palm.x/16,palm.y/16,palm.z/16);pose.mulPose(held.turn());
        drawFromGrip(p,held.item(),pose,buffers,light);pose.popPose();return true;
    }
    public static void back(LivingEntity actor,HumanoidModel<?> model,ItemStack stack,boolean harness,
                            PoseStack pose,MultiBufferSource buffers,int light){
        pose.pushPose();
        try{
            model.body.translateAndRotate(pose);
            boolean low=!harness&&dev.junran.gunworkshop.WorkshopProne.lowered(actor);
            pose.translate(0,harness?.375:low?.56:.51,harness?0:low?.415:.33);
            pose.mulPose(Axis.XP.rotationDegrees(180));
            float size=harness?1:ShieldCarry.SCALE;pose.scale(size,size,size);
            Minecraft.getInstance().getItemRenderer().renderStatic(stack,ItemDisplayContext.FIXED,light,OverlayTexture.NO_OVERLAY,
                    pose,buffers,actor.level(),actor.getId());
        }finally{pose.popPose();}
    }
    private static final class Back implements ICurioRenderer {
        static void register(){CuriosRendererRegistry.register(BallisticShields.SH32.get(),Back::new);CuriosRendererRegistry.register(BallisticShields.HARNESS.get(),Back::new);}
        @Override public <T extends LivingEntity,M extends EntityModel<T>> void render(ItemStack stack,SlotContext slot,
                PoseStack pose,RenderLayerParent<T,M> parent,MultiBufferSource buffers,int light,
                float stride,float speed,float partial,float age,float yaw,float pitch){
            if(!(parent.getModel() instanceof HumanoidModel<?> model))return;
            boolean harness=stack.is(BallisticShields.HARNESS.get());
            if(harness && !slot.identifier().equals("back"))return;
            if(!harness && (!slot.identifier().equals(dev.junran.gunworkshop.ShieldHarness.SLOT)
                    || !dev.junran.gunworkshop.ShieldHarness.worn(slot.entity())
                    || BallisticShields.isShield(slot.entity().getOffhandItem()) || BallisticShields.isShield(slot.entity().getMainHandItem())))return;
            back(slot.entity(),model,stack,harness,pose,buffers,light);
        }
    }
}
