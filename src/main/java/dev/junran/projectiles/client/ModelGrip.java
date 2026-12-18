package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.maydaymemory.mae.basic.ArrayPoseBuilder;
import com.maydaymemory.mae.basic.ZYXBoneTransformFactory;
import com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender;
import java.util.HashMap;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Bind the two independently authored hand positions to the weapon's detailed model. */
final class ModelGrip extends net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener {
    private static final com.google.gson.Gson GSON=new com.google.gson.Gson();
    record Groups(String main, String support, String stock, String sizeClass, float length, String slidingStock, String sliderBone, float travel, String poseTemplate, String sizeBone, String hinge, String[] rounds, boolean mainContact, boolean supportContact,float[] mainPoint,float[] supportPoint,boolean nativePalm,float viewReach,float[] palmFromSocket) {
        boolean rifle(){return "rifle_cradle".equals(poseTemplate);}
        boolean sniper(){return "sniper_cradle".equals(poseTemplate);}
        boolean marksman(){return "marksman_cradle".equals(poseTemplate);}
        boolean precision(){return sniper()||marksman();}
        boolean cradle(){return "pump_cradle".equals(poseTemplate)||"lever_long".equals(poseTemplate)||"box_cradle".equals(poseTemplate);}
    }
    static Groups profile(ItemStack stack) {
        var draft=DraftMannequin.forStack(stack);if(draft!=null)return draft.groups;
        return groups.get(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }
    private record Key(GeoGunModel model, ResourceLocation path, String clip, Groups groups, boolean leftMain,boolean mainOnly) {}
    record Hand(Vector3f surface, Vector3f back, String bone) {}
    record Pair(Hand main, Hand support, boolean reloadWithMain,Vector3f handleCenter,Vector3f slidingSurface) {}
    private static final Map<Key,Optional<Pair>> anchors=new HashMap<>();
    private record PalmMount(String bone,Matrix4f local) {}
    private static final Map<Key,Optional<PalmMount>> pistolMounts=new HashMap<>();

    static Matrix4f pistolPalm(GeoGunModel model,ItemStack stack){
        var resource=com.atsuishio.superbwarfare.resource.gun.GunResource.compute(stack);
        if(resource.animation==null || resource.animation.idle==null || resource.getModel().animation==null)return null;
        var key=new Key(model,resource.getModel().animation,resource.animation.idle,profile(stack),false,false);
        var mount=pistolMounts.computeIfAbsent(key,ModelGrip::mountFromIdle).orElse(null);
        if(mount==null)return null;
        var live=model.getGlobalTransform(mount.bone);
        return live==null?null:new Matrix4f(live).mul(mount.local);
    }

    // Author the contact once in grip-bone space. Animation clips move that bone and the
    // palm together, including when the source reload animates the native hand separately.
    private static Optional<PalmMount> mountFromIdle(Key key){
        var model=key.model;
        var clips=GunModelReloadListener.INSTANCE.getAnimation(key.path);
        int right=model.getIndex("righthand_pos");
        if(clips==null || right<0)return Optional.empty();
        var bone=key.groups==null?null:key.groups.main();
        if(bone==null || model.getIndex(bone)<0)bone=model.getIndex("gun")>=0?"gun":"root";
        int handle=model.getIndex(bone);
        if(handle<0)return Optional.empty();
        for(var clip:clips){
            if(!clip.getName().equals(key.clip))continue;
            var sample=model.getBaseModel().createInstance();
            sample.applyPose(blender.blend(model.getBindPose(),clip.evaluate(0)));
            var hand=new Matrix4f(sample.getGlobalTransform(handle)).invert().mul(sample.getGlobalTransform(right));
            // A one-piece mesh may have no separate handle to centre the palm on.
            if(key.groups!=null && key.groups.nativePalm())return Optional.of(new PalmMount(bone,hand));
            var pair=anchors.computeIfAbsent(key,ModelGrip::measure).orElse(null);
            var muzzle=model.getBindGlobalTransform("muzzle_pos");
            if(muzzle==null)muzzle=model.getBindGlobalTransform("flare");
            if(pair!=null && pair.handleCenter()!=null && muzzle!=null){
                var centre=new Vector3f(pair.handleCenter());
                float rear=Math.signum(centre.z-muzzle.m32()),up=Math.signum(muzzle.m31()-centre.y);
                var target=new Matrix4f(model.getBindGlobalTransform(bone)).invert().transformPosition(
                        centre.add(-.55f/16,up*1.25f/16,rear*.85f/16));
                var contact=hand.transformPosition(new Vector3f(-4.12f/16,11.85f/16,-.30f/16));
                var delta=target.sub(contact);
                hand.translateLocal(delta.x,delta.y,delta.z);
            }
            return Optional.of(new PalmMount(bone,hand));
        }
        return Optional.empty();
    }
    private record AttachmentKey(BedrockAttachmentModel model,boolean leftMain) {}
    private static final Map<AttachmentKey,Optional<Hand>> attachmentSurfaces=new HashMap<>();
    private static final Map<ResourceLocation,Groups> groups=new HashMap<>();
    private static final SimpleEulerAdditiveBlender blender=
            new SimpleEulerAdditiveBlender(new ZYXBoneTransformFactory(), ArrayPoseBuilder::new);

    ModelGrip(){super(GSON,"workshop_grips");}
    @Override protected void apply(Map<ResourceLocation,com.google.gson.JsonElement> definitions,
            net.minecraft.server.packs.resources.ResourceManager resources,net.minecraft.util.profiling.ProfilerFiller profiler) {
        groups.clear();
        definitions.forEach((key,json)->groups.put(key,GSON.fromJson(json,Groups.class)));
        anchors.clear();pistolMounts.clear();attachmentSurfaces.clear();StockFit.clear();ShoulderedPose.clear();
    }
    static Pair get(GeoGunModel model, DefaultGunResource resource, ItemStack stack, boolean leftMain) {
        return get(model,resource,stack,leftMain,false);
    }
    static Pair get(GeoGunModel model, DefaultGunResource resource, ItemStack stack, boolean leftMain, boolean mainOnly) {
        var draft=DraftMannequin.forStack(stack);if(draft!=null)return draft.hands(leftMain);
        var animation=resource.animation;
        var path=resource.getModel().animation;
        var idle=animation==null?null:animation.idle;
        var key=new Key(model,path,idle,profile(stack),leftMain,mainOnly);
        var pair=anchors.computeIfAbsent(key,ModelGrip::measure).orElse(null);
        // The factory pistol profile pins both palms to the rear group. Sample
        // the alternate idle without that constraint, keeping the original main hand.
        // A real grip attachment below has precedence over the clip contact.
        if(pair!=null&&!mainOnly&&animation!=null&&animation.idleHandGuard!=null
                &&GripResolver.trachelium(stack)&&com.atsuishio.superbwarfare.data.gun.HandGuardInfoKt.showsHandGuard(GunData.from(stack))){
            var alt=new Key(model,path,animation.idleHandGuard,null,leftMain,false);
            var guarded=anchors.computeIfAbsent(alt,k->measure(k).map(raw->{
                var hand=raw.support();
                var fore=GripSurface.closest(model,"custom_hand_guard",hand.surface(),hand.back());
                return new Pair(raw.main,fore,raw.reloadWithMain,null,null);
            })).orElse(null);
            if(guarded!=null){
                pair=new Pair(pair.main,guarded.support,pair.reloadWithMain,pair.handleCenter,null);
            }
        }
        if(pair==null || mainOnly || GunData.from(stack).attachment.id(AttachmentType.GRIP)==null)return pair;
        if(!(IClientItemExtensions.of(stack).getCustomRenderer() instanceof GeoGunRenderer renderer))return pair;
        var grip=renderer.resolveGripAttachmentRender(stack);
        if(grip==null)return pair;
        var mount=model.getBindGlobalTransform(renderer.resolveGripAttachmentBone(stack));
        if(mount==null)return pair;
        var local=attachmentSurfaces.computeIfAbsent(new AttachmentKey(grip.getModel(),leftMain),
                k->Optional.ofNullable(GripSurface.attachment(k.model,k.leftMain))).orElse(null);
        if(local==null)return pair;
        var placement=new Matrix4f(mount).mul(((CommonGunPose.MountTransform)renderer).workshop$gripMount(stack,grip.getDefinition()));
        var fore=new Hand(placement.transformPosition(new Vector3f(local.surface)),pair.support.back,local.bone);
        return new Pair(pair.main,fore,pair.reloadWithMain,pair.handleCenter,null);
    }

    private static Optional<Pair> measure(Key key) {
        if(key.path!=null && key.clip!=null){
            var clips=GunModelReloadListener.INSTANCE.getAnimation(key.path);
            if(clips!=null)for(var clip:clips) {
                if(clip.getName().equals(key.clip))return measureIdle(key.model,clip,key.groups,key.leftMain,key.mainOnly);
            }
        }
        // Explicit author contacts can be positioned even if the pack supplies no idle clip.
        return key.groups==null && !key.mainOnly?Optional.empty():measureIdle(key.model,null,key.groups,key.leftMain,key.mainOnly);
    }
    static Optional<Pair> measureIdle(GeoGunModel model,com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation clip,Groups groups,boolean leftMain){
        return measureIdle(model,clip,groups,leftMain,false);
    }
    private static Optional<Pair> measureIdle(GeoGunModel model,com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation clip,Groups groups,boolean leftMain,boolean mainOnly){
            int primary=model.getIndex("righthand_pos"),support=model.getIndex("lefthand_pos"),root=model.getIndex("root");
            if((primary<0 || support<0) && !mainOnly)return Optional.empty();
            var sample=model.getBaseModel().createInstance();
            sample.applyPose(clip==null?model.getBindPose():blender.blend(model.getBindPose(),clip.evaluate(0)));
            var toBind=root<0?new Matrix4f():new Matrix4f(model.getBindGlobalTransform("root")).mul(new Matrix4f(sample.getGlobalTransform(root)).invert());
            var mount=model.getBindGlobalTransform("thirdperson_hand");
            if(primary<0 && mount==null)return Optional.empty();
            var right=primary<0?GripSurface.palmContact(model,groups==null?null:groups.main(),
                    mount.getTranslation(new Vector3f()),new Vector3f(leftMain?1:-1,1,.35f).normalize()):
                    hand(model,new Matrix4f(toBind).mul(sample.getGlobalTransform(primary)),false,leftMain,groups);
            var left=support<0?right:hand(model,new Matrix4f(toBind).mul(sample.getGlobalTransform(support)),true,leftMain,groups);
            if(right==null || left==null)return Optional.empty();
            Vector3f handleCenter=null;
            if(groups!=null && support>=0 && "pistol".equals(groups.poseTemplate()) && groups.main()!=null && groups.support()!=null) {
                var muzzle=model.getBindGlobalTransform("muzzle_pos");
                if(muzzle==null)muzzle=model.getBindGlobalTransform("flare");
                var sights=model.getBindGlobalTransform("iron_view");
                var grip=model.getBindGlobalTransform("thirdperson_hand");
                // Mirror across the actual gun axes, including artwork bound facing +Z.
                float z=muzzle!=null && grip!=null?Math.signum(muzzle.m32()-grip.m32()):-1f;
                float y=sights!=null && grip!=null?Math.signum(sights.m31()-grip.m31()):-1f;
                boolean positive=(y*z<0)!=leftMain;
                right=GripSurface.pistolSide(model,groups.main(),right.surface(),right.back(),positive);
                left=GripSurface.pistolSide(model,groups.support(),left.surface(),left.back(),!positive);
                handleCenter=new Vector3f(right.surface()).lerp(left.surface(),.5f);
                // On a single-piece mesh the midpoint can lie inside the entire prop.
                // Optional [down, back] in model pixels from the third-person socket.
                var offset=groups.palmFromSocket();
                if(grip!=null && offset!=null && offset.length==2 && Float.isFinite(offset[0]) && Float.isFinite(offset[1]))
                    handleCenter.set(grip.m30(),grip.m31()-y*offset[0]/16f,grip.m32()-z*offset[1]/16f);
            }
            if(groups!=null && support>=0 && "smg".equals(groups.poseTemplate()) && groups.support()!=null) {
                var probe=new Vector3f(left.surface());
                var stockBone=groups.stock()==null?null:model.getBindGlobalTransform(groups.stock());
                var barrel=model.getBindGlobalTransform("muzzle_pos");
                if(barrel==null)barrel=model.getBindGlobalTransform("flare");
                if(stockBone!=null && barrel!=null) {
                    float rear=Math.signum(stockBone.m32()-barrel.m32());
                    // Sample the underside at the authored hand's depth. Keeping the front hand
                    // below the fore-end exposes the receiver above both vanilla fists.
                    probe.z+=rear*.045f;
                    var upper=model.getBindGlobalTransform("iron_view");
                    var grip=model.getBindGlobalTransform("thirdperson_hand");
                    if(upper!=null && grip!=null)probe.y+=Math.signum(grip.m31()-upper.m31())*.12f;
                    left=GripSurface.closest(model,groups.support(),probe,left.back());
                }
            }
            Vector3f slidingSurface=null;
            if(groups!=null && groups.support()!=null && groups.cradle()) {
                float depth=switch(groups.poseTemplate()){case "lever_long"->.32f;case "box_cradle"->.38f;default->.10f;};
                left=GripSurface.cradle(model,groups.support(),left,depth);
                if("pump_cradle".equals(groups.poseTemplate())&&!groups.supportContact()&&groups.supportPoint()==null)
                    slidingSurface=GripSurface.slidingSurface(model,groups.support());
            }
            boolean mainLoads=false;
            for(var bone=primary<0?null:model.getBaseModel().bone(primary);bone!=null;bone=bone.parent())
                if(bone.name().equals("magazine_pos"))mainLoads=true;
            return Optional.of(new Pair(right,left,mainLoads,handleCenter,slidingSurface));
    }

    private static Hand hand(GeoGunModel model,Matrix4f transform,boolean left,boolean leftMain,Groups groups) {
        // A hidden ancestor (scale 0) collapses the hand and its direction.
        // Sample only that contact in bind space; keep the other animated hand.
        if(!transform.isFinite() || transform.transformDirection(new Vector3f(0,-1,0)).lengthSquared()<1e-12f){
            var bind=model.getBindGlobalTransform(left?"lefthand_pos":"righthand_pos");
            if(bind==null)return null;
            transform=new Matrix4f(bind);
        }
        String group=groups==null?null:left?groups.support:groups.main;
        boolean contact=groups!=null&&(left?groups.supportContact:groups.mainContact);
        // PlayerRenderer's unposed classic arm is centred at +/-6 in X and ends at Y=12.
        float x=(left?6:-6)/16f;
        var palm=contact?model.getBindGlobalTransform(left?"lefthand_pos":"righthand_pos").getTranslation(new Vector3f())
                :transform.transformPosition(new Vector3f(x,11/16f,0));
        var local=groups==null?null:left?groups.supportPoint:groups.mainPoint;
        if(group!=null&&local!=null&&local.length==3){var target=model.getBindGlobalTransform(group);
            if(target!=null)target.transformPosition(new Vector3f(local[0],local[1],local[2]),palm);}
        var back=transform.transformDirection(new Vector3f(0,-1,0)).normalize();
        // Keep the weapon and its markings right-reading. Mirror the native hand cue across its grip line,
        // then find a point on this side of the actual geometry (also works for asymmetric receivers).
        if(leftMain) {
            var center=model.getBindGlobalTransform("thirdperson_hand");
            if(center!=null)palm.x=2*center.m30()-palm.x;
            back.x=-back.x;
        }
        if(!palm.isFinite() || !back.isFinite())return null;
        return contact?GripSurface.palmContact(model,group,palm,back):GripSurface.closest(model,group,palm,back);
    }
}
