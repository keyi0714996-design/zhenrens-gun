package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Positions the prop and both hand targets in the same player-model frame. */
final class LauncherShoulder {
    private static final java.util.Map<GeoGunModel,GripSurface.Hull[]> sections=new java.util.WeakHashMap<>();
    private static final java.util.Map<GeoGunModel,ModelGrip.Hand> extendedHands=new java.util.WeakHashMap<>();
    private LauncherShoulder(){}
    /** A yoke is located by its pads, not by the camera or muzzle. Coordinates are
     * measured in each mesh's bind frame. The two authored grips are inset from
     * the left2/right2 rotation pivots on the star cannon. */
    enum Yoke {
        STAR("left","right",6.254f,13.425f,7.9f,.87f,4.1f,1.045f),
        ARMOUR("hushou","handle",2.1f,20.0f,4.85f,-.30f,4.7f,.69f);
        final String a,b;final float y,z,xGrip,yGrip,zGrip,scale;
        Yoke(String a,String b,float y,float z,float xGrip,float yGrip,float zGrip,float scale){
            this.a=a;this.b=b;this.y=y;this.z=z;this.xGrip=xGrip;this.yGrip=yGrip;this.zGrip=zGrip;this.scale=scale;
        }
        static Yoke of(net.minecraft.world.item.ItemStack stack){
            return switch(dev.junran.gunworkshop.PointingTuning.item(stack)){
                case "superbwarfare:super_star_shooter" -> STAR;
                case "superbwarfare:raubtier" -> ARMOUR;
                default -> null;
            };
        }
        ModelGrip.Pair hands(GeoGunModel geo,int side){
            if(geo.getBindGlobalTransform(a)==null||geo.getBindGlobalTransform(b)==null)return null;
            var mid=geo.getBindGlobalTransform("root").getTranslation(new Vector3f()).add(0,yGrip/16,zGrip/16);
            if(this==ARMOUR){
                // The two plates flank one arm tunnel, not two shoulder pads.
                // Match the forearm and the opposite hand to the native asymmetric idle.
                var inner=geo.getBindGlobalTransform("root").getTranslation(new Vector3f()).add(0,2.1f/16,13.15f/16);
                return new ModelGrip.Pair(new ModelGrip.Hand(inner,new Vector3f(0,0,1),"hushou"),hand(mid,side),false,null,null);
            }
            return new ModelGrip.Pair(hand(mid,-side),hand(mid,side),false,null,null);
        }
        private ModelGrip.Hand hand(Vector3f mid,int side){
            return new ModelGrip.Hand(new Vector3f(mid).add(side*xGrip/16,0,0),new Vector3f(0,-.5f,1).normalize(),
                    this==ARMOUR?"handle":side<0?"left2":"right2");
        }
        void place(GeoGunModel geo,Matrix4f at,Vector3f right,Vector3f left,org.joml.Quaternionf torso,int side){
            var pad=geo.getBindGlobalTransform("root").getTranslation(new Vector3f()).add(0,y/16,z/16);
            var seat=this==ARMOUR
                    ?new Vector3f(right).add(new Vector3f(side*1.65f,4.40f,-.34f).rotate(torso))
                    :new Vector3f(right).lerp(left,.5f).add(new Vector3f(0,-1.9f,-.5f).rotate(torso));
            var delta=seat.div(16).sub(at.transformPosition(pad));
            at.translateLocal(delta.x,delta.y,delta.z);
        }
    }
    static ModelGrip.Pair handles(GeoGunModel geo,ModelGrip.Pair hands,int side){
        var a=geo.getBindGlobalTransform("handle");var b=geo.getBindGlobalTransform("handle2");
        if(a==null||b==null)return hands;
        var right=a.getTranslation(new Vector3f());var left=b.getTranslation(new Vector3f());
        boolean flip=side*(right.x-left.x)>0;
        return new ModelGrip.Pair(new ModelGrip.Hand(flip?left:right,hands.main().back(),flip?"handle2":"handle"),
                new ModelGrip.Hand(flip?right:left,hands.support().back(),flip?"handle":"handle2"),hands.reloadWithMain(),null,null);
    }
    static ModelGrip.Pair extended(GeoGunModel geo,ModelGrip.Pair hands,float direction){
        var front=geo.getBindGlobalTransform("qian");
        if(front==null)return hands;
        var contact=front.getTranslation(new Vector3f()).add(0,0,direction*.19f);
        var fore=extendedHands.computeIfAbsent(geo,g->GripSurface.closest(g,"qian",contact,hands.support().back()));
        return fore==null?hands:new ModelGrip.Pair(hands.main(),fore,hands.reloadWithMain(),null,null);
    }
    static float scale(GeoGunModel geo,ModelGrip.Pair hands,float original,boolean twin){
        var hull=WeaponSizes.hull(geo);
        if(hull==null)return original;
        float span=hull.max().z-hull.min().z;
        if(span<.01f)return original;
        float distance=Math.max(.01f,hands.main().surface().distance(hands.support().surface()));
        return Math.min((twin?35f:29.5f)/span,(twin?7f:5.2f)/distance)/16;
    }
    static void place(GeoGunModel geo,Matrix4f at,ModelPart head,int side,ModelGrip.Pair hands,
                      Vector3f flare,float zoom,float draw,float lift,boolean twin,float yaw,float sway){
        var box=WeaponSizes.hull(geo);
        if(box==null)return;
        var anchor=new Vector3f(hands.main().surface());
        Vector3f target;
        if(twin){
            anchor.lerp(hands.support().surface(),.5f);
            target=new Vector3f(0,8.2f-4.2f*zoom+sway+lift,-6.8f+draw);
        }else{
            var tube=geo.getBindGlobalTransform("tube");
            var center=tube!=null?tube.getTranslation(new Vector3f()):flare!=null?flare:new Vector3f(box.min()).lerp(box.max(),.5f);
            anchor.x=center.x;anchor.y=center.y;
            target=new Vector3f(side*5.25f,-.55f-1.3f*zoom+draw*3.9f+lift*2.7f+sway,-4.5f+.75f*draw);
        }
        var delta=target.rotateY(yaw).add(head.x,head.y,head.z).div(16).sub(at.transformPosition(anchor));
        at.translateLocal(delta.x,delta.y,delta.z);
        if(!twin)clear(geo,at,head,side,true);
    }
    static Vector3f clear(GeoGunModel geo,Matrix4f at,ModelPart head,int side,boolean shoulder){
        var box=WeaponSizes.hull(geo);
        if(box==null)return new Vector3f();
        // Test each axial section separately. A large forward decoration must not move the whole rig.
        var local=new Matrix4f().translation(head.x,head.y,head.z).rotateZYX(head.zRot,head.yRot,head.xRot).invert().scale(16).mul(at);
        var p=new Vector3f();float push=0;
        for(var part:sections.computeIfAbsent(geo,g->GripSurface.bodySections(g,box))){
            float minX=Float.MAX_VALUE,maxX=-Float.MAX_VALUE,minY=Float.MAX_VALUE,maxY=-Float.MAX_VALUE,minZ=Float.MAX_VALUE,maxZ=-Float.MAX_VALUE;
            for(int i=0;i<8;i++){
                local.transformPosition(p.set((i&1)==0?part.min().x:part.max().x,(i&2)==0?part.min().y:part.max().y,(i&4)==0?part.min().z:part.max().z));
                minX=Math.min(minX,side*p.x);maxX=Math.max(maxX,side*p.x);minY=Math.min(minY,p.y);maxY=Math.max(maxY,p.y);
                minZ=Math.min(minZ,p.z);maxZ=Math.max(maxZ,p.z);
            }
            float depth=Math.max(minZ-4,-4-maxZ);
            if(shoulder){
                float space=Math.max(Math.max(minY,-8-maxY),depth);
                push=Math.max(push,(4.55f-minX)*net.minecraft.util.Mth.clamp(1.55f-space,0f,1f));
            }else{
                float space=Math.max(Math.max(minX-4,-4-maxX),depth);
                push=Math.max(push,(.2f-minY)*net.minecraft.util.Mth.clamp(1.35f-space,0f,1f));
            }
        }
        var shift=shoulder?p.set(side*push,0,0):p.set(0,push,0);
        shift.rotateX(head.xRot).rotateY(head.yRot).rotateZ(head.zRot);
        at.translateLocal(shift.x/16,shift.y/16,shift.z/16);
        return shift;
    }
}
