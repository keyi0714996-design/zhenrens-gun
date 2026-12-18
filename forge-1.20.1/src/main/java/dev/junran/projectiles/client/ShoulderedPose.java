package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.joml.Matrix4f;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** A third-person stance fitted to the distances between the visible parts, in player pixels. */
record ShoulderedPose(float turn, float pocketSide, float supportElbow, float cant) {
    static ShoulderedPose fit(boolean compact,ModelGrip.Pair hands,StockFit stock) {
        if(stock==null)return null;
        var rear=hands.main().surface();
        float pixels=16*stock.scale();
        float gripSpacing=rear.distance(hands.support().surface())*pixels;
        float span=net.minecraft.util.Mth.clamp((gripSpacing-5f)/3f,0f,1f);
        float stockLength=Math.abs(stock.pad().z-rear.z)*pixels;
        float pull=net.minecraft.util.Mth.clamp((stockLength-3f)/4f,0f,1f);
        if(compact)return new ShoulderedPose(Mth.lerp(span,39,48),Mth.lerp(pull,3.8f,4.15f),.24f,2);
        return new ShoulderedPose(Mth.lerp(span,56,68),Mth.lerp(pull,4.5f,5.15f),
                Mth.lerp(span,.58f,.26f),Mth.lerp(span,4,1));
    }

    // Across the width of a solid vanilla fist the wrist can sit slightly nearer the
    // elbow while the same visible face of the gun remains in contact with the skin.
    void seatHand(Vector3f palm,Vector3f shoulder,Vector3f surface) {
        var axis=new Vector3f(shoulder).sub(palm);
        float distance=axis.length();
        float excess=distance-11.2f;
        if(excess<=0)return;
        axis.div(distance);
        var offset=new Vector3f(palm).sub(surface);
        float along=offset.dot(axis);
        float radialRoom=Math.max(0,4f-offset.lengthSquared()+along*along);
        float room=Math.max(0,(float)Math.sqrt(radialRoom)-along);
        palm.fma(Math.min(1.55f,Math.min(room,excess)),axis);
    }

    // Keep the support grip inside arm's reach as a sight or a stock moves. Both
    // grips and the stock share this small shift across the shoulder surface.
    static Vector3f fitReach(Matrix4f gun,ModelGrip.Pair hands,Vector3f shoulder,Vector3f opposite,
                             Vector3f lateral,Vector3f down,int side) {
        var main=gun.transformPosition(new Vector3f(hands.main().surface())).mul(16)
                .fma(side*.85f,lateral).fma(1.55f,down);
        var front=gun.transformPosition(new Vector3f(hands.support().surface())).mul(16)
                .fma(-side*.85f,lateral).fma(1.75f,down);
        var offset=new Vector3f();
        shorten(offset,front,opposite);
        shorten(offset,main,shoulder);
        float length=offset.length();
        if(length>2.8f)offset.mul(2.8f/length);
        return offset;
    }
    private static void shorten(Vector3f offset,Vector3f contact,Vector3f root) {
        var reach=new Vector3f(contact).add(offset).sub(root);
        float length=reach.length();
        if(length>12.1f)offset.fma((12.1f-length)/length,reach);
    }

    private record Mesh(GeoGunModel model, String bone, boolean positiveSide) {}
    private static final Map<Mesh,Optional<GripSurface.Magazine>> magazines=new HashMap<>();
    static void forget(GeoGunModel model){magazines.keySet().removeIf(k->k.model==model);}
    static void clear(){magazines.clear();}
    static GripSurface.Magazine magazine(ItemStack stack, GeoGunModel model, boolean positiveSide) {
        if(!(IClientItemExtensions.of(stack).getCustomRenderer() instanceof GeoGunRenderer renderer))return null;
        var bone=DraftMannequin.forStack(stack)==null?renderer.resolveMagazineBone(stack):"magazine_pos";
        if(bone==null)return null;
        var key=new Mesh(model,bone,positiveSide);
        return magazines.computeIfAbsent(key,k->Optional.ofNullable(
                GripSurface.magazine(k.model,k.bone,k.positiveSide))).orElse(null);
    }

    private static float window(float phase,float from,float to) {
        return (float)Mth.smoothstep(Mth.clamp((phase-from)/(to-from),0,1));
    }
    // Uniform middle stroke with short, smooth acceleration and braking at each end.
    private static float reach(float phase,float start,float end){
        float t=Mth.clamp((phase-start)/(end-start),0,1);
        return t<.2f?3.125f*t*t:t>.8f?1-3.125f*(1-t)*(1-t):(t-.1f)*1.25f;
    }
    static float contact(float phase) {return window(phase,.02f,.17f)*(1-window(phase,.83f,.99f));}

    record Exchange(Vector3f hand,Vector3f magazine,boolean hidden) {}

    // The energy pack may have only a magazine_pos locator, no selectable magazine mesh.
    // Carry it to the near hip. When prone the same arc opens to the side, above the floor.
    static Exchange supportPack(float phase,Vector3f well,Vector3f down,float side,float low) {
        var clear=new Vector3f(down).mul(4.65f).add(side*1.1f,0,0);
        clear.lerp(new Vector3f(side*4.45f,.75f,.35f),low);
        // A later floor correction lifts the entire rig. In prone space use relative
        // height so the hip target doesn't inherit that correction a second time.
        var pocket=new Vector3f(side*5.85f,11.8f,-2.75f)
                .lerp(new Vector3f(side*8.5f,3.45f,well.z+.15f),low).sub(well);
        var pickup=new Vector3f(pocket).add(0,-1.3f,-.65f*(1-low));
        var entry=new Vector3f(clear).mul(.74f).add(-side*.42f,0,0);
        Vector3f delta;
        if(phase<.32f)delta=clear.mul(reach(phase,.20f,.32f));
        else if(phase<.46f)delta=aroundShoulder(clear,pocket,reach(phase,.32f,.46f),side*low);
        else if(phase<.55f)delta=pocket.lerp(pickup,reach(phase,.46f,.55f));
        else if(phase<.76f)delta=aroundShoulder(pickup,entry,reach(phase,.55f,.76f),side*low);
        else delta=entry.mul(1-reach(phase,.76f,.84f));
        return new Exchange(delta,delta,phase>=.46f&&phase<.55f);
    }
    private static Vector3f aroundShoulder(Vector3f a,Vector3f b,float t,float side) {
        // In prone space a straight chord passes through the elbow's folding limit.
        return a.lerp(b,t).add(side*.95f*4*t*(1-t),0,0);
    }

    static Exchange tactical(dev.junran.gunworkshop.ReloadMotion clock,float phase,Vector3f rest,Vector3f well,
                             Vector3f belt,Vector3f down,Vector3f outside,float height) {
        float age=clock.age(phase),lead=clock.reach(),seat=clock.seated();
        var pocket=new Vector3f(belt).sub(well);
        var ready=new Vector3f(rest).sub(well);
        var entry=new Vector3f(down).mul(Mth.clamp(height*.60f,2.4f,4.6f)).fma(.55f,outside);
        float align=lead+(seat-lead)*.72f;
        if(age<lead){
            var hand=ready.lerp(pocket,reach(age,0,lead));
            return new Exchange(hand,new Vector3f(),age>=clock.release());
        }
        var fresh=age<align?pocket.lerp(entry,reach(age,lead,align)):entry.mul(1-reach(age,align,seat));
        return new Exchange(fresh,fresh,false);
    }

    // Body-space offsets from the installed magazine surface. The used mag continues
    // down on release; the free hand goes to a separate belt point for the fresh mag.
    static Exchange exchange(float phase,Vector3f well,Vector3f belt,Vector3f down,Vector3f outside,float height,boolean pistol,boolean quick) {
        float stroke=pistol?Mth.clamp(height+1.6f,5.8f,7.4f):Mth.clamp(height*.85f,4.2f,6.4f);
        var withdrawn=new Vector3f(down).mul(stroke).fma(pistol?2.15f:1.3f,outside);
        var beltOffset=new Vector3f(belt).sub(well);
        if(quick){
            float release=dev.junran.gunworkshop.MagazineReload.RELEASE;
            var lip=new Vector3f(withdrawn).mul(.25f);
            var hand=phase<release?lip.mul(window(phase,.025f,release)):phase<.38f?lip.lerp(beltOffset,window(phase,release,.38f)):
                    beltOffset.mul(1-window(phase,.38f,.77f));
            return new Exchange(hand,hand,phase>=release && phase<.38f);
        }
        if(phase<.315f) {
            var offset=withdrawn.mul(reach(phase,.145f,.315f));
            return new Exchange(offset,offset,false);
        }
        // A rotated or compact model can put the bind point almost on the belt.
        // Route the exchange out to the side instead of folding back at that point.
        float gap=beltOffset.length();
        if(gap<7.6f){
            var outward=new Vector3f(Math.copySign(1,belt.x),0,0);
            float along=beltOffset.dot(outward);
            float extra=Mth.sqrt(7.6f*7.6f-gap*gap+along*along)-along;
            beltOffset.fma(Math.min(extra,2.4f*(7.6f-gap)),outward);
        }
        var pickup=new Vector3f(beltOffset).add(0,-1.25f,-.65f);
        if(phase<.47f){
            var hand=withdrawn.lerp(beltOffset,reach(phase,.315f,.47f));
            return new Exchange(hand,hand,false);
        }
        if(phase<.54f){
            var hand=beltOffset.lerp(pickup,reach(phase,.47f,.54f));
            return new Exchange(hand,hand,true);
        }
        float raise=reach(phase,.54f,.76f);
        var entry=new Vector3f(down).mul(stroke*.62f).fma(pistol?1.5f:-.65f,outside);
        var fresh=pickup.lerp(entry,raise).mul(1-reach(phase,.76f,.84f));
        return new Exchange(fresh,fresh,false);
    }
}
