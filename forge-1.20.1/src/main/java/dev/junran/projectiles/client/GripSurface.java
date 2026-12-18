package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import java.util.function.Function;
import org.joml.Matrix4f;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBoneDefinition;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeGeometryWriter;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Intersectionf;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/** Sample the same cube and mesh faces used by the artwork renderer, once per hand and model. */
final class GripSurface implements VertexConsumer {
    private final Vector3f palm;
    private final Vector3f min=new Vector3f(Float.POSITIVE_INFINITY),max=new Vector3f(Float.NEGATIVE_INFINITY);
    private final Vector3f[] face={new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f()};
    private final Vector3f nearest=new Vector3f(), candidate=new Vector3f();
    private int count, faceSize;
    private float distance=Float.POSITIVE_INFINITY;
    private String current, selected;
    private GripSurface(Vector3f palm){this.palm=palm;}

    static ModelGrip.Hand closest(GeoGunModel model,String group,Vector3f palm,Vector3f back) {
        int index=group==null?-1:model.getIndex(group);
        if(index<0)return new ModelGrip.Hand(palm,back,null);
        var collector=new GripSurface(palm);
        collector.visit(model::getBindGlobalTransform,model.getBaseModel().bone(index));
        return new ModelGrip.Hand(collector.selected==null?palm:collector.nearest,back,collector.selected);
    }

    /** Measure from the near end of the authored group, including mirrored meshes. */
    static ModelGrip.Hand cradle(GeoGunModel model,String group,ModelGrip.Hand fallback,float fraction) {
        int index=model.getIndex(group);
        if(index<0)return fallback;
        var bounds=new GripSurface(null);
        bounds.visit(model::getBindGlobalTransform,model.getBaseModel().bone(index));
        var muzzle=model.getBindGlobalTransform("muzzle_pos");
        var grip=model.getBindGlobalTransform("thirdperson_hand");
        if(!bounds.min.isFinite()||muzzle==null||grip==null)return fallback;
        var probe=new Vector3f(bounds.min).lerp(bounds.max,.5f);
        probe.x=net.minecraft.util.Mth.clamp(fallback.surface().x,bounds.min.x,bounds.max.x);
        probe.y=bounds.min.y-.025f;
        probe.z=net.minecraft.util.Mth.lerp(muzzle.m32()<grip.m32()?1-fraction:fraction,bounds.min.z,bounds.max.z);
        return closest(model,group,probe,fallback.back());
    }

    /** Contact on the broad underside of the moving mesh, excluding thin upper extensions. */
    static Vector3f slidingSurface(GeoGunModel model,String group) {
        int index=model.getIndex(group);
        var front=model.getBindGlobalTransform("muzzle_pos");
        var rear=model.getBindGlobalTransform("thirdperson_hand");
        if(index<0||front==null||rear==null)return null;
        var bone=model.getBaseModel().bone(index);
        var bounds=new GripSurface(null);
        bounds.visit(model::getBindGlobalTransform,bone);
        if(!bounds.min.isFinite())return null;
        var base=new GripSurface(null);
        base.maxHeight=net.minecraft.util.Mth.lerp(.24f,bounds.min.y,bounds.max.y);
        base.visit(model::getBindGlobalTransform,bone);
        if(!base.min.isFinite()||base.max.z-base.min.z<.01f)return null;
        float inset=Math.min((base.max.z-base.min.z)*.28f,bounds.max.x-bounds.min.x);
        float z=front.m32()<rear.m32()?base.max.z-inset:base.min.z+inset;
        var probe=new Vector3f((bounds.min.x+bounds.max.x)*.5f,base.min.y-.025f,z);
        var surface=new GripSurface(probe);
        surface.visit(model::getBindGlobalTransform,bone);
        return surface.selected==null?null:surface.nearest;
    }

    static ModelGrip.Hand attachment(BedrockAttachmentModel model,boolean leftMain) {
        var roots=model.getBaseModel$superbwarfare().roots();
        // Pick the grip's middle section, clear of the mounting lug. Both passes are cached per mesh.
        var bounds=new GripSurface(null);
        for(var bone:roots)bounds.visit(model::getBindGlobalTransform,bone);
        if(!bounds.min.isFinite())return null;
        var centre=new Vector3f(bounds.min).lerp(bounds.max,.5f);
        centre.x=leftMain?bounds.max.x:bounds.min.x;
        var surface=new GripSurface(centre);
        for(var bone:roots)surface.visit(model::getBindGlobalTransform,bone);
        return surface.selected==null?null:new ModelGrip.Hand(surface.nearest,new Vector3f(),"attachment/"+surface.selected);
    }

    static ModelGrip.Hand palmContact(GeoGunModel model,String group,Vector3f palm,Vector3f back){
        var specific=closest(model,group,palm,back);
        if(specific.bone()!=null)return specific;
        var faces=new GripSurface(palm);
        faces.visibleBodyOnly=true;
        for(var root:model.getBaseModel().roots())faces.visit(model::getBindGlobalTransform,root);
        return faces.selected==null?specific:new ModelGrip.Hand(faces.nearest,back,faces.selected);
    }

    // Choose the opposing faces of the handle, below the slide. All measurements
    // are in the detailed item model's bind space and are cached by ModelGrip.
    static ModelGrip.Hand pistolSide(GeoGunModel model,String group,Vector3f nativePoint,Vector3f back,boolean positiveSide) {
        var index=model.getIndex(group);
        if(index<0)return new ModelGrip.Hand(nativePoint,back,null);
        var root=model.getBaseModel().bone(index);
        var bounds=new GripSurface(null);
        bounds.visit(model::getBindGlobalTransform,root);
        if(!bounds.min.isFinite())return new ModelGrip.Hand(nativePoint,back,null);
        var sights=model.getBindGlobalTransform("iron_view");
        var wrist=model.getBindGlobalTransform("thirdperson_hand");
        float down=sights!=null && wrist!=null?Math.signum(wrist.m31()-sights.m31()):1;
        var probe=new Vector3f(nativePoint);
        probe.x=positiveSide?bounds.max.x+.06f:bounds.min.x-.06f;
        probe.y=net.minecraft.util.Mth.lerp(down>=0?.72f:.28f,bounds.min.y,bounds.max.y);
        var mag=model.getBindGlobalTransform("magazine_pos");
        if(mag!=null)probe.z=mag.m32();
        return closest(model,group,probe,back);
    }

    static float pistolLength(GeoGunModel model,String frame) {
        var group=model.getIndex(frame);
        var grip=model.getBindGlobalTransform("thirdperson_hand");
        var muzzle=model.getBindGlobalTransform("muzzle_pos");
        if(group<0 || grip==null)return weaponSpan(model);
        var bounds=new GripSurface(null);
        bounds.visibleBodyOnly=true;
        bounds.visit(model::getBindGlobalTransform,model.getBaseModel().bone(group));
        if(!bounds.min.isFinite())return weaponSpan(model);
        float start=muzzle==null?bounds.min.z:Math.min(muzzle.m32(),bounds.min.z);
        float end=muzzle==null?bounds.max.z:Math.max(muzzle.m32(),bounds.max.z);
        return end-start;
    }

    record Magazine(Vector3f surface, float height) {}
    static Magazine magazine(GeoGunModel model, String name, boolean positiveSide) {
        int index=model.getIndex(name);
        if(index<0)return null;
        var bone=model.getBaseModel().bone(index);
        var bounds=new GripSurface(null);
        bounds.visit(model::getBindGlobalTransform,bone);
        if(!bounds.min.isFinite())return null;
        var probe=new Vector3f(bounds.min).lerp(bounds.max,.5f);
        probe.x=positiveSide?bounds.max.x:bounds.min.x;
        // Prefer the lower half which is exposed beneath the receiver.
        probe.y=bounds.min.y+(bounds.max.y-bounds.min.y)*.67f;
        var faces=new GripSurface(probe);
        faces.visit(model::getBindGlobalTransform,bone);
        return faces.selected==null?null:new Magazine(faces.nearest,bounds.max.y-bounds.min.y);
    }

    record Pad(Vector3f point, Vector3f min, Vector3f max) {}
    record Hull(Vector3f min,Vector3f max) {}
    private java.util.Set<Vector3f> points;
    static Vector3f[] opticVertices(BedrockAttachmentModel mesh) {
        var bounds=new GripSurface(null);
        bounds.points=new java.util.HashSet<>();
        for(var root:mesh.getBaseModel$superbwarfare().roots())
            bounds.visit(mesh::getBindGlobalTransform,root);
        return bounds.points.toArray(Vector3f[]::new);
    }
    static Hull launcherHull(GeoGunModel model){
        var bounds=new GripSurface(null);
        bounds.visibleBodyOnly=true;
        for(var root:model.getBaseModel().roots())if(root.name().equals("root"))
            bounds.visit(model::getBindGlobalTransform,root);
        return bounds.min.isFinite()&&bounds.max.isFinite()?new Hull(bounds.min,bounds.max):null;
    }
    // A short rear section must not inherit the height of parts far in front of it.
    // The maximum projection over these bounds encloses every rendered triangle,
    // including faces that span several sections.
    private Hull[] sections;
    private float sectionStart,sectionScale;
    static Hull[] bodySections(GeoGunModel model,Hull whole){
        var bounds=new GripSurface(null);
        bounds.visibleBodyOnly=true;
        bounds.sections=new Hull[32];
        bounds.sectionStart=whole.min.z;
        bounds.sectionScale=bounds.sections.length/Math.max(.0001f,whole.max.z-whole.min.z);
        for(var root:model.getBaseModel().roots())if(root.name().equals("root"))
            bounds.visit(model::getBindGlobalTransform,root);
        return java.util.Arrays.stream(bounds.sections).filter(java.util.Objects::nonNull).toArray(Hull[]::new);
    }
    private float rearCut=Float.NEGATIVE_INFINITY, rearSign, maxHeight=Float.POSITIVE_INFINITY;
    static Pad buttPad(Function<String,Matrix4f> transforms, Iterable<TreeBoneDefinition> roots, float rearZ) {
        var bounds = new GripSurface(null);
        for (var bone : roots) bounds.visit(transforms, bone);
        if (!bounds.min.isFinite()) return null;
        var probe = new Vector3f(bounds.min).lerp(bounds.max, .5f);
        probe.z = rearZ > 0 ? bounds.max.z + 8 : bounds.min.z - 8;
        var faces = new GripSurface(probe);
        for (var bone : roots) faces.visit(transforms, bone);
        if(faces.selected==null)return null;
        var end=new GripSurface(null);
        end.rearSign=Math.signum(rearZ);
        float span=bounds.max.z-bounds.min.z;
        end.rearCut=end.rearSign*faces.nearest.z-Math.max(.06f,span*.38f);
        for(var bone:roots)end.visit(transforms,bone);
        return new Pad(faces.nearest,end.min,end.max);
    }

    static float weaponSpan(GeoGunModel model) {
        var bounds=new GripSurface(null);
        var root=model.getIndex("root");
        if(root<0)return 0;
        bounds.visibleBodyOnly=true;
        bounds.visit(model::getBindGlobalTransform,model.getBaseModel().bone(root));
        if(!bounds.min.isFinite())return 0;
        return Math.max(bounds.max.z-bounds.min.z,Math.max(bounds.max.x-bounds.min.x,bounds.max.y-bounds.min.y));
    }

    private boolean visibleBodyOnly;
    private void visit(Function<String,Matrix4f> transforms,TreeBoneDefinition bone) {
        current=bone.name();
        if(points!=null && (current.startsWith("scope_view") || current.startsWith("division")
                || current.startsWith("cross") || current.equals("shader") || current.equals("dynamic_divison")))return;
        if(visibleBodyOnly && (current.contains("hand_pos") || current.equals("lefthand") || current.equals("righthand")
                || current.startsWith("oem_stock_") && !current.equals("oem_stock_standard")
                || current.equals("positioning") || current.equals("shell") || current.equals("bullet")))return;
        var transform=transforms.apply(current);
        var normal=transform.normal(new Matrix3f());
        count=0;faceSize=4;
        TreeGeometryWriter.writeCubesFallback(bone.cubes(),this,transform,normal,0,0,1,1,1,1);
        count=0;faceSize=3;
        TreeGeometryWriter.writePolyMeshesFallback(bone.polyMeshes(),this,transform,normal,0,0,1,1,1,1);
        for(var child:bone.childBones())visit(transforms,child);
    }
    private void triangle(Vector3f a,Vector3f b,Vector3f c) {
        Intersectionf.findClosestPointOnTriangle(a,b,c,palm,candidate);
        float d=palm.distanceSquared(candidate);
        if(d<distance){distance=d;nearest.set(candidate);selected=current;}
    }
    @Override public VertexConsumer vertex(double dx,double dy,double dz) {
        float x=(float)dx,y=(float)dy,z=(float)dz;
        if(points!=null){points.add(new Vector3f(x,y,z));return this;}
        if(sections!=null){
            int i=net.minecraft.util.Mth.clamp((int)((z-sectionStart)*sectionScale),0,sections.length-1);
            var slice=sections[i];
            if(slice==null)sections[i]=new Hull(new Vector3f(x,y,z),new Vector3f(x,y,z));
            else {slice.min.min(face[0].set(x,y,z));slice.max.max(face[0]);}
            return this;
        }
        if(palm==null){if(rearSign*z<rearCut||y>maxHeight)return this;min.min(face[0].set(x,y,z));max.max(face[0]);return this;}
        face[count++].set(x,y,z);
        if(count==faceSize){
            triangle(face[0],face[1],face[2]);
            if(faceSize==4)triangle(face[0],face[2],face[3]);
            count=0;
        }
        return this;
    }
    @Override public void endVertex(){}
    @Override public void defaultColor(int r,int g,int b,int a){}
    @Override public void unsetDefaultColor(){}
    @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
    @Override public VertexConsumer uv(float u,float v){return this;}
    @Override public VertexConsumer overlayCoords(int u,int v){return this;}
    @Override public VertexConsumer uv2(int u,int v){return this;}
    @Override public VertexConsumer normal(float x,float y,float z){return this;}
}
