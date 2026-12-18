package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.ammo.AmmoReadout;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.*;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.studio.NativeStudio;
import java.io.*;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;

/** Private render resources for one draft; the live item registry and player inventory are never changed. */
public final class DraftMannequin implements AutoCloseable {
    public final GeoGunModel model;
    public final ResourceLocation texture;
    final dev.junran.gunworkshop.studio.StudioProjects.Family family;
    final ModelGrip.Groups groups;
    final dev.junran.gunworkshop.studio.WorldMechanism.Rule pull;
    final BedrockAnimation pullKeys;
    final com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance previewMesh;
    private final ModelGrip.Pair right,left;
    private final ItemStack stack;
    private final LivingEntity owner;
    private final AmmoReadout readout=new AmmoReadout();
    private static DraftMannequin active;
    public DraftMannequin(LivingEntity owner,ItemStack stack,NativeStudio.ThirdAsset draft)throws IOException{
        this.owner=owner;this.stack=stack;this.family=draft.family();
        var codec=GunModelReloadListener.INSTANCE.getGson();
        var tree=TreeBedrockModel.bake(codec.fromJson(draft.geometry(),BedrockModelPOJO.class));
        model=new GeoGunModel(tree);
        pull=draft.pull();pullKeys=draft.pullKeys()==null?null:BedrockAnimation.createAnimation(pull.clip(),codec.fromJson(draft.pullKeys(),BedrockAnimationPOJO.class),tree);
        previewMesh=pullKeys==null?null:tree.createInstance();
        var idle=draft.idle()==null?null:BedrockAnimation.createAnimation(draft.idleName(),codec.fromJson(draft.idle(),BedrockAnimationPOJO.class),tree);
        groups=(draft.contacts().size()==0)?null:codec.fromJson(draft.contacts(),ModelGrip.Groups.class);
        right=ModelGrip.measureIdle(model,idle,groups,false).orElseThrow(()->new IOException("不能从当前模型读取主副手握点"));
        left=ModelGrip.measureIdle(model,idle,groups,true).orElseThrow(()->new IOException("不能从当前模型读取镜像握点"));
        model.setRenderHand(false);
        texture=Minecraft.getInstance().getTextureManager().register("workshop_third_draft",new DynamicTexture(NativeImage.read(new ByteArrayInputStream(draft.texture()))));
    }
    public static DraftMannequin forStack(ItemStack stack){return active!=null&&active.stack==stack?active:null;}
    ModelGrip.Pair hands(boolean leftMain){return leftMain?left:right;}
    public void preview(Runnable draw){var previous=active;try{active=this;draw.run();}finally{active=previous;}}
    void drawSkin(ItemStack stack,PoseStack p,MultiBufferSource buffers,int light){
        var tr=ThirdPerformance.trial(stack);float u=-1;
        if(pullKeys!=null&&family==dev.junran.gunworkshop.studio.StudioProjects.Family.Bow&&tr!=null&&tr.state()!=null){
            u=switch(tr.state()){case STRING_PULL->net.minecraft.util.Mth.clamp(tr.frame()/tr.book().end(tr.state()),0,1);case FULL_DRAW->1;default->-1;};}
        try{if(u>=0)dev.junran.gunworkshop.client.WorldMechanismPlayback.applyKeys(model,previewMesh,pull,pullKeys.evaluate(u*pull.end()/60f));
            model.renderToBuffer(p,buffers,texture,light,OverlayTexture.NO_OVERLAY,readout,Map.of(),null);
        }finally{if(u>=0)for(var name:pull.channels().keySet()){var bone=model.getBone(name);if(bone!=null)bone.reset();}}
    }
    /** Draw at the exact solved gun frame in the regular player held-item layer (before hand transforms). */
    public static boolean draw(LivingEntity actor,HumanoidArm side,ItemStack stack,PoseStack p,MultiBufferSource buffers,int light){
        var d=forStack(stack);if(d==null||actor!=d.owner)return false;
        var frame=CommonGunPose.gunFrame(actor,side,stack);
        if(frame!=null){p.pushPose();try{
            p.mulPoseMatrix(frame.gun());
            d.drawSkin(stack,p,buffers,light);
        }finally{p.popPose();}}
        return true; // Never draw the carrier's mesh over the draft.
    }
    public void close(){
        Minecraft.getInstance().getTextureManager().release(texture);
        WeaponSizes.forget(model);StockFit.forget(model);ShoulderedPose.forget(model);
    }
}
