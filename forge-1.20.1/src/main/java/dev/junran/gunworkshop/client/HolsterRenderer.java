package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.GunWorkshop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.*;

public final class HolsterRenderer implements ICurioRenderer {
    private static final net.minecraft.resources.ResourceLocation HIDE=new net.minecraft.resources.ResourceLocation("junran_gun_workshop:textures/entity/holster_belt.png");
    private static final net.minecraft.client.model.geom.ModelLayerLocation LAYER=new net.minecraft.client.model.geom.ModelLayerLocation(
            new net.minecraft.resources.ResourceLocation("junran_gun_workshop:holster_belt"),"main");
    public static void layers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions e){
        e.registerLayerDefinition(LAYER,HolsterRenderer::beltLayer);
    }
    private static net.minecraft.client.model.geom.builders.LayerDefinition beltLayer(){
        var mesh=new net.minecraft.client.model.geom.builders.MeshDefinition();
        var band=net.minecraft.client.model.geom.builders.CubeListBuilder.create()
                .texOffs(0,0).addBox(-4.35f,9.6f,-2.40f,8.7f,1.75f,.32f)
                .texOffs(0,0).addBox(-4.35f,9.6f,2.08f,8.7f,1.75f,.32f)
                .texOffs(0,0).addBox(-4.35f,9.6f,-2.08f,.32f,1.75f,4.16f)
                .texOffs(0,0).addBox(4.03f,9.6f,-2.08f,.32f,1.75f,4.16f)
                .texOffs(0,5).addBox(1.55f,9.45f,-2.55f,.55f,2.04f,.32f)
                .texOffs(0,5).addBox(-4.71f,9.46f,.24f,.54f,2.74f,1.15f)
                .texOffs(0,5).addBox(-5.13f,11.29f,.26f,.65f,.74f,1.11f)
                .texOffs(16,6).addBox(-.98f,9.50f,-2.64f,1.96f,.32f,.30f)
                .texOffs(16,6).addBox(-.98f,11.14f,-2.64f,1.96f,.32f,.30f)
                .texOffs(16,6).addBox(-.98f,9.82f,-2.64f,.30f,1.32f,.30f)
                .texOffs(16,6).addBox(.68f,9.82f,-2.64f,.30f,1.32f,.30f)
                .texOffs(16,6).addBox(-.17f,10.33f,-2.73f,1.15f,.25f,.30f);
        mesh.getRoot().addOrReplaceChild("strap",band,net.minecraft.client.model.geom.PartPose.ZERO);
        return net.minecraft.client.model.geom.builders.LayerDefinition.create(mesh,32,16);
    }
    public static void register(){CuriosRendererRegistry.register(GunWorkshop.HOLSTER.get(),HolsterRenderer::new);CuriosRendererRegistry.register(GunWorkshop.DOUBLE_BELT.get(),HolsterRenderer::new);}
    @Override public <T extends LivingEntity,M extends EntityModel<T>> void render(ItemStack belt,SlotContext slot,
            PoseStack pose,RenderLayerParent<T,M> parent,MultiBufferSource buffers,int light,
            float stride,float speed,float partial,float age,float yaw,float pitch){
        if(!(parent.getModel() instanceof HumanoidModel<?> model))return;
        int side=slot.entity().getMainArm()==HumanoidArm.RIGHT?-1:1;
        pose.pushPose();
        model.body.translateAndRotate(pose);
        var mc=Minecraft.getInstance();
        pose.pushPose();
        if(side>0)pose.scale(-1,1,1);
        // The same waist frame carries both the strap and the holster when crouching.
        var skin=mc.getEntityModels();
        if(bakedFor!=skin){strap=skin.bakeLayer(LAYER);bakedFor=skin;}
        strap.render(pose,buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(HIDE)),light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
        boolean two=dev.junran.gunworkshop.CowboyHolster.doubleBelt(belt);
        ItemStack parked=ItemStack.EMPTY;int parkedSide=side;
        if(slot.entity() instanceof net.minecraft.world.entity.player.Player p){for(var h:net.minecraft.world.InteractionHand.values()){var s=p.getItemInHand(h);if(dev.junran.gunworkshop.PairReload.parked(p,s)){parked=s;parkedSide=h==net.minecraft.world.InteractionHand.MAIN_HAND?side:-side;}}}
        int parkIndex=pocketIndex(belt,parkedSide!=side);
        for(int index=0;index<(two?2:1);index++){int flank=index==0?side:-side;pose.pushPose();
        pocketFrame(pose,flank);
        var stored=dev.junran.gunworkshop.CowboyHolster.pocket(belt,index);if(stored.isEmpty()&&index==parkIndex)stored=parked;
        mc.getItemRenderer().renderStatic(belt,ItemDisplayContext.FIXED,light,
                OverlayTexture.NO_OVERLAY,pose,buffers,slot.entity().level(),slot.entity().getId());
        if(dev.junran.gunworkshop.CowboyHolster.accepts(stored)){
            pose.pushPose();mount=pose.last();pose.popPose();
            try{
                mc.getItemRenderer().renderStatic(stored,ItemDisplayContext.FIXED,light,
                        OverlayTexture.NO_OVERLAY,pose,buffers,slot.entity().level(),slot.entity().getId());
            }finally{mount=null;}
        }
        pose.popPose();}
        pose.popPose();
    }
    // Called inside the native 3D item renderer. The actual gun and all its
    // configured attachments share the same frame as the leather shell.
    private net.minecraft.client.model.geom.EntityModelSet bakedFor;
    private net.minecraft.client.model.geom.ModelPart strap;
    private static PoseStack.Pose mount;
    public static boolean seating(){return mount!=null;}
    private static int pocketIndex(ItemStack belt,boolean off){
        return dev.junran.gunworkshop.CowboyHolster.doubleBelt(belt)&&((off&&dev.junran.gunworkshop.CowboyHolster.pocket(belt,1).isEmpty())||!dev.junran.gunworkshop.CowboyHolster.pocket(belt,0).isEmpty())?1:0;
    }
    private static void pocketFrame(PoseStack pose,int flank){
        pose.translate(flank*.345,.795,.14);pose.mulPose(Axis.XP.rotationDegrees(168));
        if(flank<0)pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.scale(.64f,.64f,.64f);
    }
    public static org.joml.Matrix4f pocketTarget(net.minecraft.world.entity.player.Player player,HumanoidModel<?> body,net.minecraft.world.InteractionHand hand,com.atsuishio.superbwarfare.client.model.gun.GeoGunModel gun){
        var pose=new PoseStack();body.body.translateAndRotate(pose);
        var belt=dev.junran.gunworkshop.CowboyHolster.belt(player);
        int main=player.getMainArm()==HumanoidArm.RIGHT?-1:1;
        pocketFrame(pose,pocketIndex(belt,hand==net.minecraft.world.InteractionHand.OFF_HAND)==0?main:-main);
        return inside(pose,gun)?new org.joml.Matrix4f(pose.last().pose()):null;
    }
    public static void seatGun(PoseStack pose,com.atsuishio.superbwarfare.client.model.gun.GeoGunModel model){
        if(mount==null)return;
        pose.last().pose().set(mount.pose());pose.last().normal().set(mount.normal());
        inside(pose,model);
    }
    private static boolean inside(PoseStack pose,com.atsuishio.superbwarfare.client.model.gun.GeoGunModel model){
        var drum=model.getBindGlobalTransform("lun");
        var muzzle=model.getBindGlobalTransform("muzzle_pos");
        if(drum==null)drum=model.getBindGlobalTransform("thirdperson_hand");
        if(drum==null)drum=model.getBindGlobalTransform("righthand_pos");
        if(drum==null || muzzle==null)return false;
        var origin=drum.getTranslation(new org.joml.Vector3f());
        var axis=muzzle.getTranslation(new org.joml.Vector3f()).sub(origin);
        float length=axis.length();
        if(length<.01f)return false;
        axis.div(length);
        var right=new org.joml.Vector3f(0,Math.abs(axis.y)<.95f?1:0,Math.abs(axis.y)<.95f?0:1).cross(axis).normalize();
        var up=new org.joml.Vector3f(axis).cross(right);
        var basis=new org.joml.Matrix3f().setColumn(0,right).setColumn(1,up).setColumn(2,axis);
        var orient=new org.joml.Quaternionf().rotationX((float)Math.PI/2)
                .mul(new org.joml.Quaternionf().setFromNormalized(basis).conjugate());
        pose.translate(0,.19,0);
        pose.mulPose(orient);
        float scale=.48f/length;
        pose.scale(scale,scale,scale);
        pose.translate(-origin.x,-origin.y,-origin.z);
        return true;
    }
}
