package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Work in skin pixels. An eye follows a line, so the iron-view locator may lie behind the face. */
final class ThirdPersonSight {
    private static final java.util.Map<BedrockAttachmentModel,Vector3f[]> vertices=new java.util.WeakHashMap<>();
    record Mounted(Matrix4f view,Matrix4f slot,BedrockAttachmentModel mesh) {}

    static Matrix4f locator(ItemStack stack,GeoGunModel model) {
        var mounted=mountedView(stack,model);
        return mounted!=null?mounted.view:model.getBindGlobalTransform("iron_view");
    }

    static Mounted mountedView(ItemStack stack,GeoGunModel model) {
        if(IClientItemExtensions.of(stack).getCustomRenderer() instanceof GeoGunRenderer renderer) {
            var scope=renderer.resolveScopeAttachmentRender(stack,model);
            if(scope!=null) {
                var view=scope.getModel().getBindGlobalTransform(scope.getScopeMode().viewBone());
                if(view==null)view=scope.getModel().getBindGlobalTransform("scope_view");
                var slot=scope.getBindSlotTransform();
                if(view!=null)return new Mounted(new Matrix4f(slot).mul(view),slot,scope.getModel());
            }
        }
        return null;
    }

    // The locator defines a line. Depth comes from the rendered vertices, not the
    // locator or a fixed offset for a particular model. All distances are skin pixels.
    static void alignMounted(PlayerModel<?> player,Matrix4f gun,Mounted mounted,int side,Vector3f clearance,
                             float weight,float trim,Vector3f chestNormal,float chestLimit) {
        // Upright: use the lower outside portion of the two-pixel eye on a square skin.
        var goal=mountedGoal(player,gun,mounted,new Vector3f(side*2.84f,-2.94f,-4),clearance,1,trim,chestNormal,chestLimit);
        clearance.lerp(goal,weight);
    }

    static Vector3f proneOffset(PlayerModel<?> player,Matrix4f gun,Mounted mounted,int side,float zoom,float trim){
        // When prone, the support plane has already been solved. Keep the head
        // on that frame, and move both hands with the prop as the view blends in.
        return mountedGoal(player,gun,mounted,new Vector3f(side*2.15f,-3.42f,-4),new Vector3f(),zoom,trim,null,0);
    }

    private static Vector3f mountedGoal(PlayerModel<?> player,Matrix4f gun,Mounted mounted,Vector3f eye,
                                       Vector3f clearance,float alignment,float trim,Vector3f chestNormal,float chestLimit){
        var optic=new Matrix4f(gun).mul(mounted.view);
        var axis=optic.transformDirection(new Vector3f(0,0,1));
        if(!optic.isFinite()||axis.lengthSquared()<1e-9f)return clearance;
        axis.normalize();
        var head=player.head;
        var turn=new Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
        var normal=new Vector3f(0,0,-1).rotate(turn);
        if(axis.dot(normal)<0)axis.negate();
        float facing=axis.dot(normal);
        if(facing<.5f)return clearance;
        eye.rotate(turn).add(head.x,head.y,head.z);
        var shift=eye.sub(clearance).sub(optic.getTranslation(new Vector3f()).mul(16));
        shift.fma(-shift.dot(axis),axis);
        if(shift.lengthSquared()>36)shift.normalize(6);
        var goal=shift.mul(alignment).add(clearance);
        var local=new Matrix4f().rotation(turn.conjugate()).translate(goal.x-head.x,goal.y-head.y,goal.z-head.z)
                .scale(16).mul(gun).mul(mounted.slot);
        float rear=Float.NEGATIVE_INFINITY;
        for(var v:vertices.computeIfAbsent(mounted.mesh,GripSurface::opticVertices))
            rear=Math.max(rear,local.m02()*v.x+local.m12()*v.y+local.m22()*v.z+local.m32());
        float missing=rear+4+trim+1.72f;
        if(missing>0)goal.fma(missing/facing,axis);
        if(chestNormal==null)return goal;
        // When the chest is sideways, sliding along the optical axis can move
        // into the jacket. Blend to the plane normal before that singularity.
        float depth=chestNormal.dot(goal)-chestLimit;
        if(depth>0){
            float outward=-chestNormal.dot(axis);
            var slide=new Vector3f(chestNormal).negate().lerp(axis,net.minecraft.util.Mth.clamp((outward-.05f)/.16f,0,1));
            goal.fma(depth/-chestNormal.dot(slide),slide);
        }
        return goal;
    }

    static void align(ItemStack stack,GeoGunModel model,PlayerModel<?> player,Matrix4f gun,
                      Vector3f barrel,int side,float weight,StockFit stock) {
        var head=player.head;
        if(weight<=0){seatNeck(player,gun);return;}
        var view=locator(stack,model);
        if(view==null){seatNeck(player,gun);return;}
        var optic=new Matrix4f(gun).mul(view);
        var line=optic.transformDirection(new Vector3f(0,0,1)).normalize();
        if(line.dot(gun.transformDirection(new Vector3f(barrel)))<0)line.negate();
        var pose=new Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
        var facing=pose.transform(new Vector3f(0,0,-1));
        var turn=new Quaternionf().identity().slerp(new Quaternionf().rotationTo(facing,line),weight);
        var aligned=turn.mul(pose);
        var euler=GripContact.eulerZYX(aligned);
        head.setRotation(euler.x,euler.y,euler.z);
        var eye=aligned.transform(new Vector3f(side*2f,-3.5f,-4)).add(head.x,head.y,head.z);
        var offset=optic.getTranslation(new Vector3f()).mul(16).sub(eye);
        offset.fma(-offset.dot(line),line).mul(weight);
        float length=offset.length();
        // Share the adjustment between the neck and item; keep the neck connected to the torso.
        float headShare=Math.min(.72f,1.85f/Math.max(.001f,length));
        head.setPos(head.x+headShare*offset.x,head.y+headShare*offset.y,head.z+headShare*offset.z);
        offset.mul((headShare-1)/16);
        gun.translateLocal(offset.x,offset.y,offset.z);
        if(stock!=null && stock.clearHead(gun,head,side).lengthSquared()>.0001f){
            // A full-width Minecraft jaw needs clearance behind the eye. Tuck around the
            // skin eye, keeping it on the same ray as the installed sight throughout.
            var skinEye=new Vector3f(side*2f,-3.5f,-4);
            var pivot=aligned.transform(new Vector3f(skinEye)).add(head.x,head.y,head.z);
            float low=0,high=1;
            for(int pass=0;pass<6;pass++){
                float t=pass==0 || pass==5?high:(low+high)*.5f;
                var tucked=new Quaternionf(aligned).rotateY(-side*.22f*t).rotateX(.46f*t);
                var angles=GripContact.eulerZYX(tucked);
                head.setRotation(angles.x,angles.y,angles.z);
                var center=new Vector3f(pivot).fma(1.35f*t,line).sub(tucked.transform(new Vector3f(skinEye)));
                head.setPos(center.x,center.y,center.z);
                boolean clear=stock.clearHead(gun,head,side).lengthSquared()<.0001f;
                if(!clear && pass==0)break;
                if(clear)high=t;else low=t;
            }
        }
        seatNeck(player,gun);
    }

    private static void seatNeck(PlayerModel<?> player,Matrix4f gun) {
        var head=player.head;
        // The torso top is at its pivot. Put that pivot just inside the bottom
        // face of the rotated head, including when vanilla shifts the torso to crouch.
        var rotation=new Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
        var centre=rotation.transform(new Vector3f(0,.62f,0)).add(player.body.x,player.body.y,player.body.z);
        // Shift the same display frame before solving either arm: sight alignment
        // and clearance between the jaw and the stock survive the neck constraint.
        gun.translateLocal((centre.x-head.x)/16,(centre.y-head.y)/16,(centre.z-head.z)/16);
        head.setPos(centre.x,centre.y,centre.z);
        player.hat.copyFrom(head);
    }
}
