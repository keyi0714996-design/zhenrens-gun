package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance;
import com.mojang.blaze3d.vertex.*;
import dev.junran.gunworkshop.CrematorPack;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import net.minecraft.world.phys.Vec3;
import dev.junran.projectiles.client.SpearCable;

public final class CrematorEquipment extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final WeakHashMap<LivingEntity,CarryHose> lines=new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity,Matrix4f> entityRoots=new WeakHashMap<>();
    public static void entityOrigin(LivingEntity owner,PoseStack pose){
        entityRoots.computeIfAbsent(owner,k->new Matrix4f()).set(pose.last().pose()).invert();
    }
    record Ports(Vec3 top,Vec3 bottom,Vec3 inside) {
        Vec3 middle(){return top.lerp(bottom,.5);}
        Vec3 forward(Vec3 fallback){var v=middle().subtract(inside);return v.lengthSqr()>1e-9?v.normalize():fallback;}
        Ports lensSpace(net.minecraft.client.Camera c,boolean restore){
            return new Ports(lens(top,c,restore),lens(bottom,c,restore),lens(inside,c,restore));
        }
    }
    public static Vec3 renderedMuzzle(LivingEntity owner){var m=muzzles.get(owner);return m==null?null:m.ports.middle();}
    private record Muzzle(Ports ports,Ports lens,Vec3 holderPosition,int tick,boolean first) {}
    private record HandPorts(ReviewedCremator.HandClip top,ReviewedCremator.HandClip bottom,ReviewedCremator.HandClip inside){
        Ports project(){var a=ReviewedCremator.fromHandClip(top);var b=ReviewedCremator.fromHandClip(bottom);var c=ReviewedCremator.fromHandClip(inside);
            return a!=null&&b!=null&&c!=null?new Ports(a,b,c):null;}
    }
    private static final WeakHashMap<LivingEntity,HandPorts> handPorts=new WeakHashMap<>();
    private static Vec3 lens(Vec3 p,net.minecraft.client.Camera c,boolean restore){
        var l=new Vec3(c.getLeftVector());var u=new Vec3(c.getUpVector());var f=new Vec3(c.getLookVector());
        if(restore)return c.getPosition().add(l.scale(p.x)).add(u.scale(p.y)).add(f.scale(p.z));
        var d=p.subtract(c.getPosition());return new Vec3(d.dot(l),d.dot(u),d.dot(f));
    }
    static Ports livePorts(net.minecraft.world.entity.Entity owner,Vec3 fallback,Vec3 direction){
        var m=muzzles.get(owner);var mc=Minecraft.getInstance();
        if(m!=null && m.lens!=null && owner==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson() && owner.tickCount-m.tick<=2 && owner.position().distanceToSqr(m.holderPosition)<4){
            var clip=handPorts.get(owner);if(clip!=null){var p=clip.project();if(p!=null)return p;}
            return m.lens.lensSpace(mc.gameRenderer.getMainCamera(),true);}
        return ports(owner,fallback,direction);
    }
    private static final WeakHashMap<LivingEntity,Muzzle> muzzles = new WeakHashMap<>();
    private static final Part pack = new Part("cremator_pack");
    private static final float PACK_SCALE=1.30f, PACK_Y=.354f, PACK_Z=.176f;
    private static final Part hose = new Part("cremator_hose");
    private static final Part editorGun = new Part("cremator");
    public static boolean inEditor(){return Minecraft.getInstance().screen instanceof com.atsuishio.superbwarfare.client.screens.WeaponEditScreen;}
    static void editor(net.minecraftforge.client.event.ScreenEvent.Render.Pre event){
        var mc=Minecraft.getInstance();if(!inEditor()||mc.player==null||!CrematorPack.isGun(mc.player.getMainHandItem())||editorGun.resolve()==null)return;
        var g=event.getGuiGraphics();var pose=g.pose();g.flush();pose.pushPose();
        try{
            float size=Math.min(g.guiWidth()*.48f,g.guiHeight()*.98f);
            pose.translate(g.guiWidth()*.5f,g.guiHeight()*.53f,98);
            // GUI Y points down. Flip depth with Y to preserve the gun mesh winding.
            pose.scale(size,-size,size);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-10));
            pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(71));
            pose.translate(0,0,.59);
            editorGun.instance.renderToBuffer(pose,mc.renderBuffers().bufferSource(),editorGun.texture,editorGun.mesh,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
            mc.renderBuffers().bufferSource().endBatch(editorGun.texture);mc.renderBuffers().bufferSource().endBatch(editorGun.mesh);
        }finally{pose.popPose();}
    }
    private static final ResourceLocation MINIGUN=new ResourceLocation("superbwarfare:models/bedrock/gun/minigun.geo.json");
    private record Fit(float ratio,Vector3f move) {}
    private static GeoGunModel fitted,reference;
    private static Fit fit;
    private static Fit fit(GeoGunModel gun){
        var ref=GunModelReloadListener.INSTANCE.getModel(MINIGUN);
        if(gun==fitted && ref==reference && fit!=null)return fit;
        if(ref==null)return null;
        var a=ref.getBindGlobalTransform("flare");var b=ref.getBindGlobalTransform("thirdperson_hand");
        var c=gun.getBindGlobalTransform("muzzle");var d=gun.getBindGlobalTransform("IK_right");
        if(a==null || b==null || c==null || d==null)return null;
        var muzzle=a.getTranslation(new Vector3f());var here=c.getTranslation(new Vector3f());
        float ratio=muzzle.distance(b.getTranslation(new Vector3f()))/here.distance(d.getTranslation(new Vector3f()));
        if(!(ratio>0 && Float.isFinite(ratio)))return null;
        var handle=gun.getBindGlobalTransform("foregrip_contact");
        if(handle==null)return null;
        // SBW minigun "tiba": centre of the rotated horizontal bar in model space.
        var bar=new Vector3f(0,10.29777f,-11.8319f).div(16f);
        reference=ref;fitted=gun;return fit=new Fit(ratio,new Vector3f(bar).fma(-ratio,handle.getTranslation(new Vector3f())));
    }
    public static void frameLikeMinigun(PoseStack pose,GeoGunModel gun){
        var f=fit(gun);if(f!=null){pose.translate(f.move.x,f.move.y,f.move.z);pose.scale(f.ratio,f.ratio,f.ratio);}
    }
    public static void worldSize(PoseStack p,GeoGunModel gun){var f=fit(gun);var grip=gun.getBindGlobalTransform("thirdperson_hand");if(f==null||grip==null)return;
        var v=grip.getTranslation(new Vector3f());p.translate(v.x,v.y,v.z);p.scale(f.ratio,f.ratio,f.ratio);p.translate(-v.x,-v.y,-v.z);}
    public static void alignBore(PoseStack pose,GeoGunModel model,LivingEntity owner,boolean first,float partial){
        if(owner==null||inEditor())return;
        var pivot=model.getGlobalTransform(first?"foregrip_contact":"thirdperson_hand");
        var top=model.getGlobalTransform("outlet_upper");var bottom=model.getGlobalTransform("outlet_lower");var inside=model.getGlobalTransform("outlet_inboard");
        if(pivot==null||top==null||bottom==null||inside==null)return;
        var a=pivot.getTranslation(new Vector3f());var lip=top.getTranslation(new Vector3f()).lerp(bottom.getTranslation(new Vector3f()),.5f);
        var bore=lip.sub(inside.getTranslation(new Vector3f()),new Vector3f()).normalize();
        var target=owner.getEyePosition(partial).add(owner.getViewVector(partial).scale(dev.junran.gunworkshop.CrematorJet.REACH));
        // Repeat once in the hand lens: rotating about the grip also moves the lip.
        for(int solve=0;solve<(first?2:1);solve++){
        var m=new Matrix4f(pose.last().pose()).translate(lip);
        var o=ReviewedCremator.project(m,first);if(o==null)return;
        var basis=new org.joml.Matrix3f();
        for(int i=0;i<3;i++){
            var end=ReviewedCremator.project(new Matrix4f(m).translate(i==0?.06f:0,i==1?.06f:0,i==2?.06f:0),first);
            if(end==null)return;basis.setColumn(i,end.subtract(o).toVector3f());
        }
        if(!Float.isFinite(basis.determinant())||Math.abs(basis.determinant())<1e-10)return;
        // Keep the minigun hand contact and scale; swing the bore about the grip
        // instead of drawing an S-shaped correction immediately in front of it.
        var desired=basis.invert().transform(target.subtract(o).toVector3f()).normalize();
        if(!desired.isFinite()||bore.dot(desired)<.10f)return;
        var q=new org.joml.Quaternionf().rotationTo(bore,desired);
        pose.translate(a.x,a.y,a.z);pose.mulPose(q);pose.translate(-a.x,-a.y,-a.z);
        }
    }
    public static void gauge(LivingEntity owner,GeoGunModel gun){
        var node=gun.getBone("pressure_needle");var a=gun.getBindGlobalTransform("pressure_axis");var b=gun.getBindGlobalTransform("dial");if(node==null||a==null||b==null)return;
        var axis=a.getTranslation(new Vector3f()).sub(b.getTranslation(new Vector3f())).normalize();float fuel=owner==null?0:CrematorPack.fraction(CrematorPack.tank(owner));
        node.rotation.rotationAxis((float)Math.toRadians(30-240*fuel),axis.x,axis.y,axis.z);
    }
    private static final Matrix4f eyeFromGun=new Matrix4f();
    public static void carryFirst(PoseStack pose,GeoGunModel model,LivingEntity holder,float partial){
        var dial=model.getGlobalTransform("dial");if(dial==null)return;
        var mv=com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix();
        var eye=new Matrix4f(mv).mul(pose.last().pose());
        var proj=com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix();
        float scale=eye.getColumn(0,new org.joml.Vector4f()).length();
        if(!(scale>1e-4f)||Math.abs(eye.determinant())<1e-6f)return;
        float aim=net.minecraft.util.Mth.clamp((float)com.atsuishio.superbwarfare.event.ClientEventHandler.zoomTime,0,1);
        float lift=CrematorFeedback.lift(partial);
        // Frame the actual dial and front bar through an upright, right-handed lens.
        // The rear grip is behind the hand camera; don't put an invented hand on the dial.
        float depth=(.195f+.018f*aim)*scale;
        var anchor=new Vector3f((.32f-.065f*aim)*depth/proj.m00(),(-.43f+.08f*aim+.04f*lift)*depth/proj.m11(),-depth);
        var d=dial.getTranslation(new Vector3f());
        var target=new Matrix4f().translation(anchor).rotateZ((6-2*aim)*net.minecraft.util.Mth.DEG_TO_RAD)
                .rotateY((8-2*aim)*net.minecraft.util.Mth.DEG_TO_RAD).rotateX((-2+2.6f*lift+aim)*net.minecraft.util.Mth.DEG_TO_RAD)
                .scale(scale).translate(-d.x,-d.y,-d.z);
        pose.mulPoseMatrix(eye.invert().mul(target));
        eyeFromGun.set(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
    }
    public static Matrix4f supportHand(GeoGunModel gun){
        var fit=fit(gun);var grip=gun.getGlobalTransform("foregrip_contact");if(grip==null||fit==null)return null;
        // Fit the knuckles to mesh 16's rubber barrel (cap to ferrule) around
        // the incoming wrist. The whole forearm stays on the player's left.
        var x=eyeFromGun.transformDirection(new Vector3f(1,.465f,0)).normalize();
        var y=new Vector3f(.26f,.59f,-.765f).normalize();x.fma(-x.dot(y),y).normalize();
        var z=new Vector3f(x).cross(y);
        var viewBasis=new org.joml.Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,z);
        var parent=new org.joml.Matrix3f(eyeFromGun);float scale=parent.getColumn(0,new Vector3f()).length();
        if(!(scale>1e-4f))return null;
        var basis=new Matrix4f(parent.invert().mul(viewBasis)).scale(scale/fit.ratio).scale(.66f,1,.78f);
        var player=Minecraft.getInstance().player;float palmX=player!=null&&player.getModelName().equals("slim")?5.5f:6;
        return basis.setTranslation(grip.getTranslation(new Vector3f()).sub(basis.transformDirection(new Vector3f(palmX/16,11.8f/16,0))));
    }
    static Ports ports(net.minecraft.world.entity.Entity owner,Vec3 fallback,Vec3 axis){
        var m=muzzles.get(owner);var mc=Minecraft.getInstance();
        if(owner!=null && m!=null && m.first==(owner==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())
                && owner.tickCount-m.tick<=2 && owner.position().distanceToSqr(m.holderPosition)<4){
            // The minigun hand lens places a visually correct muzzle more than two world
            // blocks from the gameplay origin. Validate holder continuity instead. Mixing
            // that muzzle with fallback ports in the following samples kinks a stationary jet.
            return m.first && m.lens!=null?m.lens.lensSpace(mc.gameRenderer.getMainCamera(),true):m.ports;
        }
        var up=new Vec3(0,1,0).subtract(axis.scale(axis.y));
        if(up.lengthSqr()<.001)up=new Vec3(1,0,0);
        up=up.normalize().scale(.04);return new Ports(fallback.add(up),fallback.subtract(up),fallback.subtract(axis.scale(.1)));
    }
    private static final class Part {
        final ResourceLocation model;
        final RenderType texture, mesh;
        GeoGunModel baked;
        TreeModelInstance instance;
        Part(String name) {
            model=CrematorPack.id("models/bedrock/gun/"+name+".geo.json");
            texture=RenderType.entityCutoutNoCull(CrematorPack.id("textures/bedrock/gun/"+name+".png"));
            mesh=com.github.mcmodderanchor.simplebedrockmodel.v1.client.renderer.BedrockModelRenderTypes.polyMeshCutout(CrematorPack.id("textures/bedrock/gun/"+name+".png"));
        }
        TreeModelInstance resolve() {
            var current=GunModelReloadListener.INSTANCE.getModel(model);
            if (current!=baked) { baked=current; instance=current==null?null:current.getBaseModel().createInstance(); }
            return instance;
        }
    }
    private CrematorEquipment(PlayerRenderer parent) { super(parent); }
    public static void addLayers(EntityRenderersEvent.AddLayers event) {
        for(var skin:event.getSkins()){
            PlayerRenderer renderer=event.getSkin(skin);
            if(renderer!=null)renderer.addLayer(new CrematorEquipment(renderer));
        }
    }
    public static void gun(LivingEntity owner,ItemStack stack,GeoGunModel model,boolean firstPerson,PoseStack pose,MultiBufferSource buffers) {
        if(owner==null || !CrematorPack.equipped(owner))return;
        var socket=model.getGlobalTransform("hose_connect");var mc=Minecraft.getInstance();
        float partial=mc.getFrameTime();
        if(firstPerson&&socket!=null){
                // The local torso is culled in first person. Project its worn fitting
                // into this hand's lens, then bend the same hose from there to the socket.
                float yaw=net.minecraft.util.Mth.rotLerp(partial,owner.yBodyRotO,owner.yBodyRot)*net.minecraft.util.Mth.DEG_TO_RAD;
                var fitting=pack.resolve()==null?null:pack.instance.getLocatorTransform("hose_attach");
                if(fitting!=null){var local=fitting.getTranslation(new Vector3f());
                var body=owner.getPosition(partial).add(new Vec3(local.x*PACK_SCALE*.9375,
                    owner.getEyeHeight()-.215-(PACK_Y-local.y*PACK_SCALE)*.9375,
                    -(PACK_Z-local.z*PACK_SCALE)*.9375).yRot(-yaw));
                var back=CrematorPlume.shaderPack()?ReviewedCremator.handLocal(pose.last().pose(),body):SpearCable.localPoint(pose.last().pose(),body);
                if(back!=null && back.lengthSquared()<24)
                    drawHose(pose,buffers,back,socket.getTranslation(new Vector3f()),-.23f,
                            mc.getEntityRenderDispatcher().getPackedLightCoords(owner,partial));}
        }
        var a=model.getGlobalTransform("outlet_upper");var b=model.getGlobalTransform("outlet_lower");
        var igniter=model.getGlobalTransform("pilot_lip");var behind=model.getGlobalTransform("outlet_inboard");
        if(a==null || b==null || igniter==null || behind==null)return;
        if(!CrematorPlume.shadow() && (owner!=mc.getCameraEntity() || firstPerson==mc.options.getCameraType().isFirstPerson())){
            if(firstPerson)handPorts.put(owner,new HandPorts(ReviewedCremator.handClip(new Matrix4f(pose.last().pose()).mul(a)),
                ReviewedCremator.handClip(new Matrix4f(pose.last().pose()).mul(b)),ReviewedCremator.handClip(new Matrix4f(pose.last().pose()).mul(behind))));
            var top=ReviewedCremator.project(new Matrix4f(pose.last().pose()).mul(a),firstPerson);
            var bottom=ReviewedCremator.project(new Matrix4f(pose.last().pose()).mul(b),firstPerson);
            var inside=ReviewedCremator.project(new Matrix4f(pose.last().pose()).mul(behind),firstPerson);
            if(top!=null && bottom!=null && inside!=null){var cam=mc.gameRenderer.getMainCamera();
                var ports=new Ports(top,bottom,inside);
                muzzles.put(owner,new Muzzle(ports,firstPerson?ports.lensSpace(cam,false):null,owner.position(),owner.tickCount,firstPerson));
                if(firstPerson)CrematorStream.hand(owner,ports);}
        }
        if(CrematorPack.ready(owner,stack))
            ReviewedCremator.held(pose,buffers,a.getTranslation(new Vector3f()),b.getTranslation(new Vector3f()),
                behind.getTranslation(new Vector3f()),igniter.getTranslation(new Vector3f()),owner,partial);
    }
    @Override public void render(PoseStack pose,MultiBufferSource buffers,int light,AbstractClientPlayer player,
            float swing,float speed,float partial,float age,float yaw,float pitch) {
        if(!CrematorPack.equipped(player) || player.isInvisible() || pack.resolve()==null)return;
        var root=new Matrix4f(pose.last().pose());
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        // Body-local +Y points down. The tank's authored +Y is up; +Z on
        // the liner faces the wearer. Seat the upper webbing at shoulder height.
        pose.translate(0,PACK_Y,PACK_Z);pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(180));
        pose.scale(PACK_SCALE,PACK_SCALE,PACK_SCALE);
        pack.instance.renderToBuffer(pose,buffers,pack.texture,pack.mesh,light,OverlayTexture.NO_OVERLAY);
        tankLamp(buffers,pose,CrematorPack.fraction(CrematorPack.tank(player)),light);
        var attach=pack.instance.getLocatorTransform("hose_attach");
        var parked=pack.instance.getLocatorTransform("hose_parking");
        if(attach!=null && parked!=null && hose.resolve()!=null) {
            var start=attach.getTranslation(new Vector3f());
            var end=parked.getTranslation(new Vector3f());
            if(CrematorPack.isGun(player.getMainHandItem())){
                var carry=dev.junran.projectiles.client.CommonGunPose.frame(player);
                var gun=editorGun.resolve()==null?null:editorGun.baked;
                var origin=entityRoots.get(player);
                if(carry!=null&&gun!=null&&origin!=null){
                    // Native hose_connect is the remote tip of the quick coupling, 1.45 skin
                    // pixels out in space. Seat our last ring on the metal mouth of part 09.
                    var fitting=new Vector3f(2.334f,-1.013f,-4.741f).div(16);
                    var tip=gun.getBindGlobalTransform("outlet_upper");
                    var gr=carry.gun();var endRoot=gr.transformPosition(fitting);
                    var packRoot=new Matrix4f(root).invert().mul(pose.last().pose());
                    var nodes=tip==null?null:lines.computeIfAbsent(player,k->new CarryHose()).update(player,getParentModel(),
                            new Matrix4f(origin).mul(root),packRoot,start,endRoot,gr,tip.getTranslation(new Vector3f()),partial);
                    if(nodes!=null){MultiBufferSource curved=type->new HoseBend(buffers.getBuffer(type),pose.last(),nodes);
                        hose.instance.renderToBuffer(new PoseStack(),curved,hose.texture,hose.mesh,light,OverlayTexture.NO_OVERLAY);}
                    else drawHose(pose,buffers,start,packRoot.invert().transformPosition(endRoot),-.52f,light);
                }
            }else {lines.remove(player);drawHose(pose,buffers,start,end,.44f,light);}
        }
        pose.popPose();
    }
    // Native m_fuel primitive: one recessed face, emissive_color=(.9998,1,0),
    // progress_bar=1. Sample that same face in the approved pack atlas (surface_76).
    private static final ResourceLocation PACK_SKIN=CrematorPack.id("textures/bedrock/gun/cremator_pack.png");
    private static void tankLamp(MultiBufferSource buffers,PoseStack pose,float fraction,int light){
        float fill=net.minecraft.util.Mth.clamp(fraction,0,1);
        lampSection(buffers.getBuffer(pack.texture),pose,0,1,0xff111118,light);
        if(fill>0)lampSection(buffers.getBuffer(RenderType.eyes(PACK_SKIN)),pose,
                0,fill,-1,LightTexture.FULL_BRIGHT);
    }
    private static void lampSection(VertexConsumer out,PoseStack pose,float lo,float hi,int tint,int light){
        for(int k=0;k<4;k++){
            boolean left=k==0||k==1;float t=k==0||k==3?lo:hi;
            out.vertex(pose.last().pose(),left?-.01249295f:.01249295f,.02105582f+.16324807f*t,tint==-1?-.23152f:-.23130f)
                .color(tint).uv(left?.669677797f:.663818297f,.912302039f+.037758784f*t)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.last().normal(),0,0,-1).endVertex();
        }
    }
    private static void drawHose(PoseStack pose,MultiBufferSource buffers,Vector3f start,Vector3f end,float sag,int light){
        if(hose.resolve()==null)return;
        MultiBufferSource curved=type->new HoseBend(buffers.getBuffer(type),pose.last(),start,end,sag);
        hose.instance.renderToBuffer(new PoseStack(),curved,hose.texture,hose.mesh,light,OverlayTexture.NO_OVERLAY);
    }
    private static final class HoseBend implements VertexConsumer {
        private final VertexConsumer out;
        private final PoseStack.Pose pose;
        private final Vector3f a,b,side=new Vector3f(),up=new Vector3f(),tangent=new Vector3f();
        private final float sag;
        private Vector3f[] path,axisX,axisY,along;
        private final Vector3f at=new Vector3f();
        HoseBend(VertexConsumer out,PoseStack.Pose pose,Vector3f a,Vector3f b,float sag) {
            this.out=out;this.pose=pose;this.a=a;this.b=b;this.sag=sag;
        }
        HoseBend(VertexConsumer out,PoseStack.Pose pose,Vector3f[] nodes){
            this(out,pose,nodes[0],nodes[nodes.length-1],0);path=nodes;
            int n=nodes.length;axisX=new Vector3f[n];axisY=new Vector3f[n];along=new Vector3f[n];
            for(int i=0;i<n;i++){
                var t=along[i]=new Vector3f(nodes[Math.min(i+1,n-1)]).sub(nodes[Math.max(0,i-1)]);
                if(t.lengthSquared()<1e-8f)t.set(0,1,0);else t.normalize();
                var x=axisX[i]=i==0?new Vector3f(1,0,0):new Vector3f(axisX[i-1]);
                x.fma(-x.dot(t),t);
                if(x.lengthSquared()<.0001f){x.set(0,0,1);if(Math.abs(x.dot(t))>.95f)x.set(0,1,0);x.fma(-x.dot(t),t);}
                x.normalize();axisY[i]=new Vector3f(t).cross(x);
            }
        }
        public VertexConsumer vertex(double dx,double dy,double dz){
            float x=(float)dx,y=(float)dy,z=(float)dz;
            float t=net.minecraft.util.Mth.clamp(Math.abs(z)/(30.4f/16),0,1);
            if(path!=null){
                float s=t*(path.length-1);int i=Math.min((int)s,path.length-2);float u=s-i;
                at.set(path[i]).lerp(path[i+1],u);side.set(axisX[i]).lerp(axisX[i+1],u);up.set(axisY[i]).lerp(axisY[i+1],u);
                tangent.set(along[i]).lerp(along[i+1],u);
                at.fma(x,side).fma(y,up);out.vertex(pose.pose(),at.x,at.y,at.z);return this;
            }
            tangent.set(b).sub(a).add(0,4*sag*(1-2*t),0);
            if(tangent.lengthSquared()<1e-8f)tangent.set(0,1,0);
            tangent.normalize();
            side.set(0,0,1).cross(tangent);
            if(side.lengthSquared()<.0001f)side.set(1,0,0).cross(tangent);
            side.normalize();tangent.cross(side,up);
            out.vertex(pose.pose(),a.x+(b.x-a.x)*t+side.x*x+up.x*y,
                a.y+(b.y-a.y)*t+4*sag*t*(1-t)+side.y*x+up.y*y,a.z+(b.z-a.z)*t+side.z*x+up.z*y);
            return this;
        }
        public void endVertex(){out.endVertex();}
        public void defaultColor(int r,int g,int b,int a){out.defaultColor(r,g,b,a);}
        public void unsetDefaultColor(){out.unsetDefaultColor();}
        public VertexConsumer color(int r,int g,int b,int a){out.color(r,g,b,a);return this;}
        public VertexConsumer uv(float u,float v){out.uv(u,v);return this;}
        public VertexConsumer overlayCoords(int u,int v){out.overlayCoords(u,v);return this;}
        public VertexConsumer uv2(int u,int v){out.uv2(u,v);return this;}
        public VertexConsumer normal(float x,float y,float z){
            out.normal(pose.normal(),side.x*x+up.x*y-tangent.x*z,side.y*x+up.y*y-tangent.y*z,side.z*x+up.z*y-tangent.z*z);return this;
        }
    }
}
