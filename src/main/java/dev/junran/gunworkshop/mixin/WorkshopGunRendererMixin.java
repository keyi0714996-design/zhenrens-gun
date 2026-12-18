package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.client.renderer.gun.GunRenderContext;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.maydaymemory.mae.blend.EulerAdditiveBlender;
import dev.junran.projectiles.client.WorkshopPoses;
import dev.junran.projectiles.client.CommonGunPose;
import dev.junran.gunworkshop.client.ShieldFirstPerson;
import dev.junran.gunworkshop.client.PistolMagazineExchange;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.entity.HumanoidArm;
import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.Map;
import java.util.EnumMap;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.junran.projectiles.client.GripContact;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GeoGunRenderer.class,remap=false)
abstract class WorkshopGunRendererMixin implements CommonGunPose.MountTransform {
    @Inject(method="ammoFocusBone",at=@At("RETURN"),cancellable=true)
    private void workshop$bowSelector(GeoGunModel model,CallbackInfoReturnable<String> result){
        if(dev.junran.projectiles.BowShaftRules.bocek(workshop$drawn)
                &&model.getIndex(result.getReturnValue())<0&&model.getIndex("body")>=0)
            result.setReturnValue("body");
    }
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="renderModel",
        at=@At(value="INVOKE",ordinal=0,target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleFlashRenderer;resolveFlareTransform(Lcom/atsuishio/superbwarfare/client/model/gun/GeoGunModel;Lnet/minecraft/world/item/ItemStack;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Z)Lorg/joml/Matrix4f;"),require=1,allow=1)
    private Matrix4f workshop$emission(Matrix4f resolved,PoseStack pose,ItemDisplayContext view,ItemStack stack,
            MultiBufferSource buffers,int light,int overlay,float partial,
            @com.llamalad7.mixinextras.sugar.Local(ordinal=0) GeoGunModel model){
        dev.junran.gunworkshop.client.ModelSocket.capture(pose,view,stack,model,resolved,partial);
        return resolved;
    }
    // In F5 the native renderer only resolves the flash *after* hasShot(). Read
    // the same animated transform before that gate so the very first shot works.
    @Inject(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/GunRenderContext;isMainArm()Z"),require=1,allow=1)
    private void workshop$worldEmission(PoseStack pose,ItemDisplayContext view,ItemStack stack,
            MultiBufferSource buffers,int light,int overlay,float partial,CallbackInfo ci,
            @com.llamalad7.mixinextras.sugar.Local(ordinal=0) GeoGunModel model,
            @com.llamalad7.mixinextras.sugar.Local(ordinal=0) Matrix4f attachment){
        var player=net.minecraft.client.Minecraft.getInstance().player;
        if(player==null||GunRenderContext.entity()!=player)return;
        if(!dev.junran.gunworkshop.MuzzleOrigin.enabled(player.level(),false)
                &&!dev.junran.gunworkshop.MuzzleOrigin.enabled(player.level(),true))return;
        boolean alt=com.atsuishio.superbwarfare.data.gun.ActiveGun.isDeployed(GunData.from(stack),true);
        var sub=alt?((GeoGunRenderer)(Object)this).resolveSubWeaponFlareTransform(stack,model):null;
        var resolved=com.atsuishio.superbwarfare.client.renderer.gun.MuzzleFlashRenderer.INSTANCE
                .resolveFlareTransform(model,stack,attachment,sub,alt);
        dev.junran.gunworkshop.client.ModelSocket.capture(pose,view,stack,model,resolved,partial);
    }
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/model/gun/GeoGunModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/resources/ResourceLocation;IILcom/atsuishio/superbwarfare/client/renderer/ammo/AmmoReadout;Ljava/util/Map;Lnet/minecraft/resources/ResourceLocation;)V"))
    private void workshop$pendants(GeoGunModel model,PoseStack pose,MultiBufferSource buffers,net.minecraft.resources.ResourceLocation texture,int light,int overlay,com.atsuishio.superbwarfare.client.renderer.ammo.AmmoReadout readout,Map<?,?> glows,net.minecraft.resources.ResourceLocation last,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original){
        var view=workshop$view;
        var actor=view.firstPerson()?net.minecraft.client.Minecraft.getInstance().player:GunRenderContext.entity();
        var drawn=workshop$drawn;
        dev.junran.gunworkshop.client.StudioPendants.render(model,actor,drawn,view,workshop$partial,()->dev.junran.gunworkshop.client.StudioMountVisibilityView.draw(drawn,model,()->{dev.junran.projectiles.client.ArrowPalette.draw(drawn,model,pose,buffers,light,overlay,()->original.call(model,pose,buffers,texture,light,overlay,readout,glows,last));dev.junran.gunworkshop.client.StudioReadouts.draw(model,drawn,actor,pose,buffers,light,overlay);dev.junran.gunworkshop.client.PartEffectPlayback.draw(actor,view,drawn,model,pose,buffers,light);}));
    }
    // The two native first-person flash checks compare against MAIN_HAND even when
    // the correct model, attachment transform and animation are already selected.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="renderModel",
        at=@At(value="FIELD",target="Lnet/minecraft/world/InteractionHand;MAIN_HAND:Lnet/minecraft/world/InteractionHand;"),
        slice=@Slice(from=@At(value="INVOKE",ordinal=0,target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleFlashRenderer;resolveFlareTransform(Lcom/atsuishio/superbwarfare/client/model/gun/GeoGunModel;Lnet/minecraft/world/item/ItemStack;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Z)Lorg/joml/Matrix4f;"),
        to=@At(value="INVOKE",ordinal=0,target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleFlashRenderer;renderShot(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lorg/joml/Matrix4f;FFLkotlin/jvm/functions/Function3;)V")),require=2,allow=2)
    private net.minecraft.world.InteractionHand workshop$flashHand(net.minecraft.world.InteractionHand authored){
        var hand=ShieldFirstPerson.animationHand();return hand!=null&&dev.junran.gunworkshop.DualPistols.paired(net.minecraft.client.Minecraft.getInstance().player)?hand:authored;
    }
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/GunRenderContext;isMainArm()Z"))
    private boolean workshop$pairedWorldFlash(boolean main){
        var actor=GunRenderContext.entity();
        return main||dev.junran.gunworkshop.DualPistols.paired(actor)
                ||dev.junran.gunworkshop.GunHandling.exclusiveHand(actor)==net.minecraft.world.InteractionHand.OFF_HAND;
    }
    @Redirect(method="submitMuzzleSample",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/ActiveGun;stackOf(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$lightOwner(net.minecraft.world.entity.player.Player actor,Matrix4f transform,GeoGunModel model,ItemStack drawn,Matrix4f flare,Matrix4f attachment){
        return dev.junran.gunworkshop.DualPistols.paired(actor)?drawn:com.atsuishio.superbwarfare.data.gun.ActiveGun.stackOf(actor);
    }
    @Shadow public abstract GeoGunRenderer.AttachmentRenderData resolveGripAttachmentRender(ItemStack stack);
    @Shadow public abstract String resolveGripAttachmentBone(ItemStack stack);
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/GeoGunRenderer;resolveArmAnchorsForDraw(Lcom/atsuishio/superbwarfare/client/model/gun/GeoGunModel;Lnet/minecraft/world/item/ItemDisplayContext;)Ljava/util/Map;"))
    private Map<HumanoidArm,Matrix4f> workshop$follow(GeoGunRenderer renderer,GeoGunModel model,ItemDisplayContext view,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Map<HumanoidArm,Matrix4f>> original){
        var anchors=original.call(renderer,model,view);if(!view.firstPerson()||ShieldFirstPerson.inPair())return anchors;
        return dev.junran.gunworkshop.client.HandBindingView.apply(workshop$drawn,model,anchors,b->{
            var grip=resolveGripAttachmentRender(workshop$drawn);if(grip==null)return null;
            var expected=com.atsuishio.superbwarfare.resource.model.AttachmentModelReloadListener.INSTANCE.getModel(net.minecraft.resources.ResourceLocation.parse(b.asset()));if(expected!=grip.getModel())return null;
            var mount=model.getGlobalTransform(resolveGripAttachmentBone(workshop$drawn));var part=grip.getModel().getGlobalTransform(b.part());if(mount==null||part==null)return null;
            return new Matrix4f(mount).mul(attachmentTransform(workshop$drawn,AttachmentType.GRIP,grip.getDefinition())).mul(part);
        });
    }
    @Shadow @Final private static EulerAdditiveBlender BLENDER;
    @Shadow public abstract GeoGunRenderer.ScopeRenderData resolveScopeAttachmentRender(ItemStack stack,GeoGunModel model);
    @Shadow protected abstract Matrix4f attachmentTransform(ItemStack stack,AttachmentType slot,AttachmentDefinition definition);
    @Override public Matrix4f workshop$gripMount(ItemStack stack,AttachmentDefinition definition) {
        return attachmentTransform(stack,AttachmentType.GRIP,definition);
    }
    @Override public Matrix4f workshop$stockMount(ItemStack stack,AttachmentDefinition definition) {
        return attachmentTransform(stack,AttachmentType.STOCK,definition);
    }
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/StaticGunRenderer;tryRender(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)Z"))
    private boolean workshop$mountedMesh(com.atsuishio.superbwarfare.client.renderer.gun.StaticGunRenderer renderer,
            ItemStack gun,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffers,int light,int overlay,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original){
        if(context==ItemDisplayContext.FIXED && net.neoforged.fml.ModList.get().isLoaded("curios")
                && dev.junran.gunworkshop.client.HolsterRenderer.seating())return false;
        if(dev.junran.gunworkshop.client.WorldMechanismPlayback.detailed(gun,context))return false;
        return original.call(renderer,gun,context,pose,buffers,light,overlay);
    }
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;gunRootMoveV2(Lcom/mojang/blaze3d/vertex/PoseStack;FFFZ)V"))
    private void workshop$steadyEdit(PoseStack p,float x,float y,float z,boolean sprint,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original){
        if(dev.junran.gunworkshop.CrematorPack.isGun(workshop$drawn) && net.minecraft.client.Minecraft.getInstance().screen instanceof com.atsuishio.superbwarfare.client.screens.WeaponEditScreen)return;
        original.call(p,x,y,z,sprint);
    }
    @Unique private float workshop$partial;
    @Unique private ItemStack workshop$drawn=ItemStack.EMPTY;

    @Unique private ItemDisplayContext workshop$view=ItemDisplayContext.NONE;
    @Unique private dev.junran.gunworkshop.client.PairMagazineDrop.Saved workshop$drop;

    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method="renderModel")
    private void workshop$shieldArmOwner(PoseStack matrices,ItemDisplayContext view,ItemStack stack,
            MultiBufferSource buffers,int light,int overlay,float partial,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original){
        float lower=(view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||view==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
                ?dev.junran.projectiles.client.ParkourBridge.extraPass(GunRenderContext.entity(),partial):0;
        if(lower>=1)return;
        if((view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||view==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)&&GunRenderContext.entity() instanceof net.minecraft.world.entity.player.Player holder){
            var slide=dev.junran.projectiles.client.ParkourBridge.slideHand(holder);
            if(slide==null&&dev.junran.gunworkshop.PairReload.parked(holder,stack))return;
        }
        var previous=dev.junran.gunworkshop.client.BallisticShieldView.enterGun(view,stack);
        var exchange=PistolMagazineExchange.begin(view,stack);
        var oldDrop=workshop$drop;workshop$drop=null;
        if(view.firstPerson()||lower>0)matrices.pushPose();
        try{
            if(lower>0)dev.junran.projectiles.client.ParkourBridge.lowerWorld(matrices,lower);
            if(view.firstPerson())dev.junran.gunworkshop.client.PointingReticle.pose(matrices,stack);
            original.call(matrices,view,stack,buffers,light,overlay,partial);
        }
        finally{if(view.firstPerson()||lower>0)matrices.popPose();
            if(workshop$drop!=null)workshop$drop.restore();workshop$drop=oldDrop;
            PistolMagazineExchange.end(exchange);dev.junran.gunworkshop.client.BallisticShieldView.leaveGun(previous);}
    }
    // While the paired hand leaves the screen, keep an authored grip and suppress
    // the ordinary two-handed reload clip that would return the used mag to the well.
    @org.spongepowered.asm.mixin.injection.ModifyArg(method="renderModel",index=1,at=@At(value="INVOKE",target="Lcom/maydaymemory/mae/blend/EulerAdditiveBlender;blend(Lcom/maydaymemory/mae/basic/Pose;Lcom/maydaymemory/mae/basic/Pose;)Lcom/maydaymemory/mae/basic/Pose;"))
    private com.maydaymemory.mae.basic.Pose workshop$pairGrip(com.maydaymemory.mae.basic.Pose original){
        if(workshop$view.firstPerson()&&dev.junran.gunworkshop.bridge.PackBridge.authorLoader(workshop$drawn)){
            var level=net.minecraft.client.Minecraft.getInstance().level;
            var strip=level==null?null:dev.junran.gunworkshop.AmmoStrip.motion(workshop$drawn,level.getGameTime(),workshop$partial);
            if(strip!=null){var clips=GunModelReloadListener.INSTANCE.getAnimation(GunResource.compute(workshop$drawn).getModel().animation);
                if(clips!=null)for(var clip:clips)if(clip.getName().equals(strip.empty()?"reload_empty":"reload_tactical"))return clip.evaluate(Math.min(clip.getSpecifiedEndTimeS(),strip.elapsed()/20f));}
        }
        if(workshop$view.firstPerson()&&!ShieldFirstPerson.inPair())
            return PistolMagazineExchange.tacticalPose(workshop$drawn,workshop$partial,original);
        if(!workshop$view.firstPerson()||!ShieldFirstPerson.inPair()||!dev.junran.gunworkshop.DualPistols.paired(net.minecraft.client.Minecraft.getInstance().player)
            ||dev.junran.gunworkshop.DualPistols.magazinePhase(workshop$drawn,workshop$partial)<0)return original;
        var res=GunResource.compute(workshop$drawn);var path=res.getModel().animation;if(path==null)return original;
        var clips=GunModelReloadListener.INSTANCE.getAnimation(path);
        if(clips!=null)for(var clip:clips)if(clip.getName().equals(res.animation.idle))return clip.evaluate(0);
        return original;
    }

    @Inject(method="renderFirstPerson",at=@At("HEAD"),cancellable=true)
    private void workshop$offCamera(net.minecraft.client.player.LocalPlayer actor,ItemStack stack,ItemDisplayContext view,
            PoseStack pose,MultiBufferSource buffers,int light,float partial,CallbackInfo ci){
        if(view.firstPerson()&&dev.junran.projectiles.client.ParkourBridge.progress(actor,partial)>=1){ci.cancel();return;}
        if(view.firstPerson() && dev.junran.gunworkshop.CrematorPack.isGun(stack) && dev.junran.gunworkshop.client.CrematorEquipment.inEditor()){ci.cancel();return;}
        if(ShieldFirstPerson.inPair() || !view.firstPerson() || !ItemStack.isSameItem(stack,actor.getMainHandItem()))return;
        if(dev.junran.gunworkshop.client.BallisticShieldView.raised(actor,net.minecraft.world.InteractionHand.OFF_HAND,partial)
                || dev.junran.gunworkshop.WorkshopAbilities.raised(actor,actor.getMainHandItem()))ci.cancel();
    }
    @Inject(method="handForContext",at=@At("HEAD"),cancellable=true)
    private void workshop$shieldGunSlot(ItemDisplayContext view,CallbackInfoReturnable<net.minecraft.world.InteractionHand> cir){
        var hand=ShieldFirstPerson.animationHand();
        if(hand!=null && view.firstPerson())cir.setReturnValue(hand);
    }
    @Inject(method="renderModel",at=@At("HEAD"))
    private void workshop$stack(PoseStack matrices, ItemDisplayContext view, ItemStack stack,MultiBufferSource buffers,
                                 int light,int overlay,float partial,CallbackInfo ci) {
        workshop$drawn=stack; workshop$view=view; workshop$partial=partial;
    }

    @Inject(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/GeoGunRenderer;applyCustomAnimations(Lnet/minecraft/world/item/ItemStack;Lcom/atsuishio/superbwarfare/client/model/gun/GeoGunModel;Lnet/minecraft/world/item/ItemDisplayContext;F)V"))
    private void workshop$toss(PoseStack pose,ItemDisplayContext view,ItemStack stack,MultiBufferSource buffers,
                               int light,int overlay,float partial,CallbackInfo ci){
        if(view.firstPerson()){
            dev.junran.projectiles.client.CommonGunPose.carryView(pose,view,stack);
            if(!ShieldFirstPerson.inPair())dev.junran.gunworkshop.client.StudioLean.hands(pose,partial,0);
            if(dev.junran.gunworkshop.CrematorPack.isGun(stack)){
                var gun=com.atsuishio.superbwarfare.resource.model.GunModelReloadListener.INSTANCE.getModel(
                        dev.junran.gunworkshop.CrematorPack.id("models/bedrock/gun/cremator.geo.json"));
                if(gun!=null){pose.translate(0,-.045,0);dev.junran.gunworkshop.client.CrematorEquipment.frameLikeMinigun(pose,gun);
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(2.6f*dev.junran.gunworkshop.client.CrematorFeedback.lift(partial)));}
            }
            var actor=net.minecraft.client.Minecraft.getInstance().player;
            float weight=dev.junran.gunworkshop.CowboyDraw.visualWeight(actor,stack,partial);
            if(weight>0){
                float side=view==ItemDisplayContext.FIRST_PERSON_LEFT_HAND?-1:1;
                float fromBelt=1-dev.junran.gunworkshop.CowboyDraw.liftProgress(actor,partial);
                pose.translate(side*(.08f+.10f*fromBelt)*weight,-(.115f+.36f*fromBelt)*weight,.1f*fromBelt*weight);
                pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-43*fromBelt*weight));
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(side*10*weight));
            }
        }
        long release=dev.junran.gunworkshop.SealedMagazine.releaseAt(stack);
        var world=net.minecraft.client.Minecraft.getInstance().level;
        if(release>0 && world!=null && (view.firstPerson() || view==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND)){
            float phase=net.minecraft.util.Mth.clamp(1f-(release-world.getGameTime()-partial)/dev.junran.gunworkshop.SealedMagazine.RELEASE_TICKS,0f,1f);
            float hand=view==ItemDisplayContext.FIRST_PERSON_LEFT_HAND || view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND?-1:1;
            pose.translate(-hand*.14*phase,-.05*phase,-.07*phase);
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(hand*32*phase));
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-14*phase));
        }
    }

    @Unique private Vector3f workshop$contact(ItemStack stack,GeoGunModel model) {
        var profile=WorkshopPoses.profile(stack);
        if(profile==null)return null;
        var id=GunData.from(stack).attachment.id(AttachmentType.GRIP);
        if(id==null)return null;
        var marker=profile.gripBones().get(id.toString());
        if(marker==null)return null;
        var mount=model.getGlobalTransform("grip_pos");
        var target=model.getGlobalTransform(marker);
        var def=AttachmentDefinition.from(id);
        if(mount==null || target==null || def==null)return null;
        var local=new Matrix4f(mount).invert().mul(target);
        return new Matrix4f(mount).mul(attachmentTransform(stack,AttachmentType.GRIP,def)).mul(local).getTranslation(new Vector3f());
    }

    @Inject(method="resolveArmAnchorsForDraw",at=@At("RETURN"),cancellable=true)
    private void workshop$palm(GeoGunModel model,ItemDisplayContext view,CallbackInfoReturnable<Map<HumanoidArm,Matrix4f>> cir) {
        if(view.firstPerson()){
            if(dev.junran.gunworkshop.CrematorPack.isGun(workshop$drawn)){
                var left=dev.junran.gunworkshop.client.CrematorEquipment.supportHand(model);
                cir.setReturnValue(left==null?Map.of():Map.of(HumanoidArm.LEFT,left));return;
            }
            var current=cir.getReturnValue();
            if(ShieldFirstPerson.inPair()){
                // The offhand animation can leave the right wrist in its unposed location.
                // Reuse the item's authored idle contact in the live model's local space.
                if(dev.junran.projectiles.client.ParkourBridge.climbHand(net.minecraft.client.Minecraft.getInstance().player)==net.minecraft.world.InteractionHand.OFF_HAND
                        ||dev.junran.gunworkshop.GunHandling.classify(workshop$drawn)==dev.junran.gunworkshop.GunHandling.SIDEARM){
                    var mount=CommonGunPose.pistolPalm(model,workshop$drawn);
                    if(mount!=null){
                        var both=new EnumMap<HumanoidArm,Matrix4f>(HumanoidArm.class);
                        both.putAll(current);both.put(HumanoidArm.RIGHT,mount);cir.setReturnValue(both);
                    }
                }
                return;
            }
            if(dev.junran.gunworkshop.bridge.PackBridge.originalMotion(workshop$drawn))return;
            var rig=dev.junran.gunworkshop.client.SinglePistolView.weight(view,workshop$drawn,workshop$partial);
            var nativeLeft=current.get(HumanoidArm.LEFT);
            var left=PistolMagazineExchange.support(nativeLeft);
            var support=dev.junran.projectiles.client.CylinderReloadPose.firstStripHand(workshop$drawn,model,workshop$partial,left);
            var main=rig>0?dev.junran.gunworkshop.client.SinglePistolView.gunHand(model,workshop$drawn,current.get(HumanoidArm.RIGHT),rig):null;
            if(support==null && rig>0){
                float free=dev.junran.gunworkshop.client.SinglePistolView.freeWeight(workshop$partial);
                if(free>0 && left==nativeLeft)support=dev.junran.gunworkshop.client.SinglePistolView.freeHand(model,left,free);
                support=dev.junran.gunworkshop.client.SinglePistolView.drawSweep(model,workshop$drawn,support==null?left:support,workshop$partial);
            }
            if(support==null && left!=nativeLeft)support=left;
            if(main!=null || support!=null){
                var anchors=new EnumMap<HumanoidArm,Matrix4f>(HumanoidArm.class);
                anchors.putAll(current);
                if(main!=null)anchors.put(HumanoidArm.RIGHT,main);
                if(support!=null)anchors.put(HumanoidArm.LEFT,support);
                cir.setReturnValue(anchors);return;
            }
        }
        if(!view.firstPerson() || cir.getReturnValue().containsKey(HumanoidArm.LEFT))return;
        if(GunData.from(workshop$drawn).reloading())return;
        var contact=workshop$contact(workshop$drawn,model);
        var original=model.getGlobalTransform("lefthand_pos");
        if(contact==null || original==null)return;
        var hand=new Matrix4f(original).setTranslation(0,0,0);
        var pivot=hand.transformDirection(new Vector3f(6f/16,11f/16,0));
        hand.setTranslation(contact.sub(pivot));
        var anchors=new EnumMap<HumanoidArm,Matrix4f>(HumanoidArm.class);
        anchors.putAll(cir.getReturnValue());anchors.put(HumanoidArm.LEFT,hand);cir.setReturnValue(anchors);
    }

    @ModifyArg(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/GeoGunRenderer;selectGunModel(Lcom/atsuishio/superbwarfare/resource/ModelResource;Lcom/atsuishio/superbwarfare/data/gun_skin/GunSkinInfo;Z)Lcom/atsuishio/superbwarfare/client/renderer/gun/GeoGunRenderer$SelectedGunModel;"),index=2)
    private boolean workshop$gripDetail(boolean useLod) {
        if(workshop$view==ItemDisplayContext.FIXED && net.neoforged.fml.ModList.get().isLoaded("curios")
                && dev.junran.gunworkshop.client.HolsterRenderer.seating())return false;
        return useLod && !dev.junran.gunworkshop.client.WorldMechanismPlayback.detailed(workshop$drawn,workshop$view) && !CommonGunPose.needsGripModel(workshop$drawn,workshop$view);
    }

    @Inject(method="applyCustomAnimationsByScript",at=@At("RETURN"))
    private void workshop$firstPersonRounds(ItemStack stack,GeoGunModel model,ItemDisplayContext view,float partial,CallbackInfo ci) {
        var level=net.minecraft.client.Minecraft.getInstance().level;
        if(dev.junran.gunworkshop.CrematorPack.isGun(stack)){
            var owner=view.firstPerson()?net.minecraft.client.Minecraft.getInstance().player:GunRenderContext.entity();
            dev.junran.gunworkshop.client.CrematorEquipment.gauge(owner,model);}
        if(level!=null && !dev.junran.gunworkshop.bridge.PackBridge.originalMotion(stack) && stack.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS)){
            var cylinder=model.getBone("lun");
            long tick=level.getGameTime();
            // The stock charge clip also turns this bone. Display the one authoritative chamber angle.
            if(cylinder!=null)cylinder.rotation.rotationZ(dev.junran.gunworkshop.RevolverCylinder.angle(stack,tick,partial)*net.minecraft.util.Mth.DEG_TO_RAD);
            float beat=dev.junran.gunworkshop.RevolverCylinder.hammer(stack,tick,partial);
            if(beat>0){
                var hammer=model.getBone("jichui");
                if(hammer!=null)hammer.rotation.rotationX(-50f*beat*net.minecraft.util.Mth.DEG_TO_RAD);
                var trigger=model.getBone("banji2");
                if(trigger!=null)trigger.rotation.rotateX(-9f*beat*net.minecraft.util.Mth.DEG_TO_RAD);
            }
        }
        if(view.firstPerson())dev.junran.projectiles.client.CylinderReloadPose.firstPerson(stack,model,partial);
        else dev.junran.gunworkshop.client.WorldMechanismPlayback.draw(stack,model,view,GunRenderContext.entity(),partial);
    }

    @Inject(method="renderModel",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/GeoGunRenderer;renderBarrelExtension(Lnet/minecraft/world/item/ItemStack;Lcom/atsuishio/superbwarfare/client/model/gun/GeoGunModel;)V"))
    private void workshop$singleFrame(PoseStack pose,ItemDisplayContext view,ItemStack stack,MultiBufferSource buffers,
            int light,int overlay,float partial,CallbackInfo ci,@com.llamalad7.mixinextras.sugar.Local GeoGunModel model){
        dev.junran.gunworkshop.client.BalancePlayback.held(pose,model,stack,view,partial);
        if(view.firstPerson()&&com.atsuishio.superbwarfare.event.ClientEventHandler.isEditing&&com.atsuishio.superbwarfare.event.ClientEventHandler.editingAttachmentType<0&&"cyber_armorer:3516".equals(dev.junran.gunworkshop.bridge.PackBridge.source(stack))){
            var grip=model.getGlobalTransform("thirdperson_hand");var muzzle=model.getGlobalTransform("muzzle_flash");
            if(grip!=null&&muzzle!=null){var mid=grip.getTranslation(new org.joml.Vector3f()).lerp(muzzle.getTranslation(new org.joml.Vector3f()),.45f);
                var mv=com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix();var proj=com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix();var at=new org.joml.Matrix4f(mv).mul(pose.last().pose()).transformPosition(mid);
                if(at.z<-.02f){var ndc=proj.transformProject(new org.joml.Vector3f(at));var shift=new org.joml.Matrix4f(mv).invert().transformDirection(new org.joml.Vector3f(-ndc.x*(-at.z)/proj.m00(),(-.09f-ndc.y)*(-at.z)/proj.m11(),0));pose.last().pose().translateLocal(shift.x,shift.y,shift.z);}}

        }
        if(view.firstPerson() && dev.junran.gunworkshop.CrematorPack.isGun(workshop$drawn)){
            dev.junran.gunworkshop.client.CrematorEquipment.carryFirst(pose,model,net.minecraft.client.Minecraft.getInstance().player,workshop$partial);return;}
        if(view.firstPerson()&&dev.junran.gunworkshop.bridge.PackBridge.source(stack)!=null&&!com.atsuishio.superbwarfare.event.ClientEventHandler.isEditing){
            var scope=resolveScopeAttachmentRender(stack,model);
            dev.junran.gunworkshop.client.ImportedView.align(pose,stack,model,scope,ShieldFirstPerson.inPair());
        }
        if(ShieldFirstPerson.inPair())return;
        float weight=dev.junran.gunworkshop.client.SinglePistolView.weight(view,workshop$drawn,workshop$partial);
        if(weight>0){
            dev.junran.gunworkshop.client.SinglePistolView.frame(pose,workshop$drawn,weight);
        }
        if(view.firstPerson()){
            dev.junran.gunworkshop.client.SinglePistolView.runningFrame(pose,stack,partial,weight);
            PistolMagazineExchange.frameInsertion(stack,model,pose,partial);
            dev.junran.gunworkshop.client.MagazineExit.frameRelease(stack,model,pose,partial);
        }
    }

    @Inject(method="applyModelBonePositioning",at=@At("RETURN"))
    private void workshop$heldFrame(PoseStack pose,GeoGunModel model,com.atsuishio.superbwarfare.resource.ModelResource resource,
                                      ItemDisplayContext view,CallbackInfo ci) {
        if(view==ItemDisplayContext.FIXED && dev.junran.gunworkshop.CowboyHolster.accepts(workshop$drawn)
                && net.neoforged.fml.ModList.get().isLoaded("curios"))dev.junran.gunworkshop.client.HolsterRenderer.seatGun(pose,model);
        if(view!=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && view!=ItemDisplayContext.THIRD_PERSON_LEFT_HAND)return;
        if(dev.junran.gunworkshop.CrematorPack.isGun(workshop$drawn)){if(CommonGunPose.place(pose,view,model,workshop$drawn))return;dev.junran.gunworkshop.client.CrematorEquipment.worldSize(pose,model);
            dev.junran.gunworkshop.client.CrematorEquipment.alignBore(pose,model,GunRenderContext.entity(),false,workshop$partial);return;}
        if(CommonGunPose.place(pose,view,model,workshop$drawn))return;
        var profile=WorkshopPoses.profile(workshop$drawn);
        if(profile!=null && profile.heldRig()!=null && GunRenderContext.isMainArm()) {
            float partial=net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            GripContact.place(workshop$drawn,model,pose,profile.heldRig(),workshop$contact(workshop$drawn,model),partial);
        } else CommonGunPose.sizeNative(pose,model,workshop$drawn);
    }

    @Inject(method="renderProjectileBone", at=@At("HEAD"), cancellable=true)
    private void workshop$emptyChannel(ItemStack stack, GeoGunModel model, CallbackInfo ci) {
        if (!stack.is(dev.junran.gunworkshop.SpearLoading.SINGLE_SHAFT)) return;
        var data = GunData.from(stack);
        // The first-person pickup is at 0.5 / 2.958 s, the world clip at 0.343 / 2 s.
        if (data.reloading() ? data.reload.currentProgress() >= .17f : data.ammo.get() > 0) return;
        model.showProjectileBone(java.util.List.of(), data.projectileBoneNames());
        ci.cancel();
    }

    @Inject(method="renderAttachments",at=@At("HEAD"))
    private void workshop$socket(ItemStack stack,GeoGunModel model,ItemDisplayContext view,PoseStack pose,MultiBufferSource buffers,
                                  int light,int overlay,CallbackInfo ci) {
        if(view.firstPerson()){
            dev.junran.gunworkshop.client.MagazineExit.remember(stack,model,pose);
            workshop$drop=dev.junran.gunworkshop.client.PairMagazineDrop.apply(stack,model,pose,workshop$partial);
            ShieldFirstPerson.alignLoading(stack,model,pose);
            PistolMagazineExchange.unshielded(stack,model,pose,workshop$partial);
        }
        if(view.firstPerson())dev.junran.projectiles.client.CylinderReloadPose.firstStrip(stack,model,workshop$partial,pose,buffers,light);
        if (workshop$view.firstPerson() || workshop$view == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || workshop$view == ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            dev.junran.gunworkshop.client.ImportedLaserView.capture(view.firstPerson()?net.minecraft.client.Minecraft.getInstance().player:GunRenderContext.entity(),stack,model,pose,view);
            if (dev.junran.gunworkshop.CrematorPack.isGun(stack)) {
                var holder=workshop$view.firstPerson()?net.minecraft.client.Minecraft.getInstance().player:GunRenderContext.entity();
                dev.junran.gunworkshop.client.CrematorEquipment.gun(holder,stack,model,workshop$view.firstPerson(),pose,buffers);
                return;
            }
            var id=GunData.from(stack).attachment.id(AttachmentType.LOWER_RAIL);
            if (net.minecraft.resources.ResourceLocation.parse("junran_hd2:s11_reel").equals(id)) {
                var grip=model.getGlobalTransform("lower_rail_pos");
                var def=AttachmentDefinition.from(id);
                var owner=workshop$view.firstPerson()?net.minecraft.client.Minecraft.getInstance().player:GunRenderContext.entity();
                if(grip!=null && def!=null) dev.junran.projectiles.client.SpearCable.socket(owner,
                    new Matrix4f(pose.last().pose()).mul(grip).mul(attachmentTransform(stack,AttachmentType.LOWER_RAIL,def)),workshop$view.firstPerson());
            }
        }
    }

    @Inject(method="renderGripAttachment",at=@At("HEAD"))
    private void workshop$measure(ItemStack stack,GeoGunModel model,PoseStack pose,MultiBufferSource buffers,
                                  int light,int overlay,CallbackInfo ci) {
        if(GunRenderContext.entity()==null || !GunRenderContext.isMainArm())return;
        var profile=WorkshopPoses.profile(stack);
        if(profile!=null && profile.heldRig()!=null)return;
        var point=workshop$contact(stack,model);
        if(point!=null)GripContact.measure(stack,pose.last().pose(),point);
    }

    @Inject(method="applyCustomAnimations",at=@At("HEAD"))
    private void workshop$heldClip(ItemStack stack,GeoGunModel model,ItemDisplayContext view,float partial,CallbackInfo ci) {
        if(view!=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND && view!=ItemDisplayContext.THIRD_PERSON_LEFT_HAND)return;
        var data=GunData.from(stack);
        if(GunRenderContext.entity()!=null && CommonGunPose.needsGripModel(stack,view)){
            var iterative=dev.junran.projectiles.client.IterativeGunPose.sample(GunRenderContext.entity(),data,partial);
            if(iterative!=null && !stack.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS)){
                if(!dev.junran.gunworkshop.client.WorldMechanismPlayback.managed(stack,iterative.clip()))iterative.poseGun(data,model,false);
                return;
            }
            var gripStyle=dev.junran.projectiles.client.GripResolver.style(stack);
            if(dev.junran.gunworkshop.GunHandling.worldFamily(stack)==dev.junran.gunworkshop.GunHandling.SHOTGUN
                    ||gripStyle==dev.junran.gunworkshop.GripTuning.Style.GRENADE
                    ||gripStyle==dev.junran.gunworkshop.GripTuning.Style.SPECIAL_SHOTGUN){
                if(data.bolt.actionTimer.get()>0&&!data.reloading()){
                    dev.junran.projectiles.client.IterativeGunPose.poseBolt(data,model,partial);return;
                }
                if(data.reloading()){
                    float progress=net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.lerp(partial,data.reload.previousProgress(),data.reload.currentProgress()),0,1);
                    var whole=dev.junran.projectiles.client.IterativeGunPose.whole(data,progress);
                    if(whole!=null&&!dev.junran.gunworkshop.client.WorldMechanismPlayback.managed(stack,whole.clip()))whole.poseGun(data,model,false);
                    return;
                }
            }
        }
        var holder=GunRenderContext.entity();
        if(holder==null || !GunRenderContext.isMainArm())return;
        var pose=WorkshopPoses.sample(holder,stack,partial);
        if(pose==null || pose.clip()==null || dev.junran.gunworkshop.client.WorldMechanismPlayback.managed(stack,pose.clip()))return;
        var path=GunResource.compute(stack).getModel().animation;
        if(path==null)return;
        var clips=GunModelReloadListener.INSTANCE.getAnimation(path);
        if(clips==null)return;
        for(var clip:clips) if(pose.clip().equals(clip.getName())) {
            model.applyPose(BLENDER.blend(model.getBindPose(),clip.evaluate(pose.phase()*clip.getSpecifiedEndTimeS())));
            return;
        }
    }
}
