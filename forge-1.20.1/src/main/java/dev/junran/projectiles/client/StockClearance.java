package dev.junran.projectiles.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Reserve space for the jacket and armor after the body, gun and hands have all been posed. */
final class StockClearance {
    private StockClearance() {}

    static Vector3f fit(LivingEntity actor, PlayerModel<?> model, Matrix4f gun, StockFit stock, int side,
                        Vector3f mainRoot, Vector3f foreRoot, Vector3f main, Vector3f fore, float low, boolean cradle,
                        float highPose, float atSide, ThirdPersonSight.Mounted mounted, float sightBlend) {
        var chest=model.body;
        var turn=new Quaternionf().rotationZYX(chest.zRot,chest.yRot,chest.xRot);
        var center=new Vector3f(chest.x,chest.y,chest.z);
        boolean armor=!actor.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
        var bounds=new Matrix4f().scale(16).mul(gun).mul(stock.sectionTransform());
        var a=stock.section().min();var b=stock.section().max();
        var vertices=new Vector3f[8];
        for(int i=0;i<8;i++)vertices[i]=bounds.transformPosition(new Vector3f((i&1)==0?a.x:b.x,(i&2)==0?a.y:b.y,(i&4)==0?a.z:b.z));
        float helmet=actor.getItemBySlot(EquipmentSlot.HEAD).isEmpty()?.53f:1.08f;
        var best=new Vector3f();
        if(!cradle){
            var back=new Vector3f(0,0,1).rotate(turn);
            float surface=Math.min(armor?-3.15f:-2.45f,back.dot(new Vector3f(mainRoot).sub(center))-(armor?3.30f:2.55f));
            float rear=-Float.MAX_VALUE;
            var corner=new Vector3f();
            for(var v:vertices)rear=Math.max(rear,back.dot(corner.set(v).sub(center)));
            var delta=new Vector3f();var displaced=new Matrix4f();
            for(int i=0;i<12;i++){
                delta.set(best);
                reach(best,fore,foreRoot,10.58f,false);reach(best,main,mainRoot,10.58f,false);
                if(rear+back.dot(best)>surface)best.fma(surface-rear-back.dot(best),back);
                best.add(stock.clearHead(displaced.set(gun).translateLocal(best.x/16,best.y/16,best.z/16),model.head,side,helmet));
                if(best.distanceSquared(delta)<.00001f)break;
            }
        }else{
            // A single continuous supporting plane avoids swapping sides when the
            // sleeve turns through the torso during a stride. Work in posed space.
            // Sweep from the jacket's front to its actual side. Projecting the
            // whole turned chest onto the camera's X axis held the mesh away
            // from the waist even where the jacket recedes behind the arm.
            var back=new Vector3f(0,0,1).rotate(turn);
            var inward=new Vector3f(-side,0,0).rotate(turn);
            var normal=back;
            var head=model.head;
            var headTurn=new Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
            var down=new Vector3f(0,1,0).rotate(headTurn);
            float top=Float.POSITIVE_INFINITY,rear=-Float.MAX_VALUE,inner=-Float.MAX_VALUE;
            for(var v:vertices){
                top=Math.min(top,down.dot(v));
                rear=Math.max(rear,back.dot(v));
                inner=Math.max(inner,inward.dot(v));
            }
            float ceiling=helmet+.18f+down.dot(head.x,head.y,head.z)-top;
            // The closest corner to the side need not be the closest one to
            // the front. Sweep the local bounds, not one diagonal vertex.
            float front=back.dot(center)-(armor?3.12f:2.39f)-rear;
            if(atSide>0){
                normal=new Vector3f(back).lerp(inward,atSide).normalize();
                float sideGap=inward.dot(center)-(armor?5.12f:4.39f)-inner;
                front=front*normal.dot(back)+sideGap*normal.dot(inward);
            }
            float blend=highPose*highPose*net.minecraft.util.Mth.clamp((down.y-.58f)/.28f,0,1);
            var horizontal=new Vector3f(normal.x,0,normal.z);
            horizontal.div(Math.max(.05f,horizontal.lengthSquared()));
            var delta=new Vector3f();var displaced=new Matrix4f();
            for(int i=0;i<12;i++){
                delta.set(best);
                reach(best,fore,foreRoot,11.55f,false);
                reach(best,main,mainRoot,11.35f,false);
                if(blend>0){
                    float level=(ceiling-down.x*best.x-down.z*best.z)/down.y;
                    best.y+=blend*(net.minecraft.util.Mth.clamp(level,-2.5f,2.5f)-best.y);
                }
                float depth=normal.dot(best)-front;
                if(depth>0)best.fma(-depth,horizontal);
                best.add(stock.clearHead(displaced.set(gun).translateLocal(best.x/16,best.y/16,best.z/16),head,side,helmet));
                if(best.distanceSquared(delta)<.00001f)break;
            }
            if(mounted!=null)
                ThirdPersonSight.alignMounted(model,gun,mounted,side,best,sightBlend,helmet,normal,front);
        }
        best.mul(1-low*low);
        gun.translateLocal(best.x/16,best.y/16,best.z/16);
        return best;
    }

    private static void reach(Vector3f move,Vector3f hand,Vector3f root,float reach,boolean level){
        var delta=new Vector3f(hand).add(move).sub(root);
        if(level){
            reach=(float)Math.sqrt(Math.max(0,reach*reach-delta.y*delta.y));
            delta.y=0;
        }
        float length=delta.length();
        if(length>reach)move.fma((reach-length)/length,delta);
    }
}
