package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.gunworkshop.WorkshopStock;
import dev.junran.gunworkshop.client.StockExtensionView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The pad is a point on the rendered buttplate. Changing a stock never rescales the receiver. */
record StockFit(Vector3f pad, float scale, String slider, float sliderZ, GripSurface.Pad section, Matrix4f sectionTransform) {
    private record Part(GeoGunModel model, String group, float rear) {}
    private record Accessory(BedrockAttachmentModel model, float rear,String pad) {}
    private static final Map<Part, Optional<GripSurface.Pad>> pads = new HashMap<>();
    private static final Map<Accessory, Optional<GripSurface.Pad>> accessories = new HashMap<>();
    static void forget(GeoGunModel model){pads.keySet().removeIf(k->k.model==model);}

    Vector3f clearHead(Matrix4f gun, net.minecraft.client.model.geom.ModelPart head, int side) {
        return clearHead(gun,head,side,.25f);
    }

    Vector3f clearHead(Matrix4f gun, net.minecraft.client.model.geom.ModelPart head, int side, float margin) {
        var rotation=new org.joml.Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
        var transform=new Matrix4f().rotation(new org.joml.Quaternionf(rotation).conjugate())
                .translate(-head.x,-head.y,-head.z).scale(16).mul(gun).mul(sectionTransform);
        var min=new Vector3f(Float.POSITIVE_INFINITY); var max=new Vector3f(Float.NEGATIVE_INFINITY);
        var a=section.min(); var b=section.max(); var point=new Vector3f();
        for(int i=0;i<8;i++) {
            transform.transformPosition(point.set((i&1)==0?a.x:b.x,(i&2)==0?a.y:b.y,(i&4)==0?a.z:b.z));
            min.min(point); max.max(point);
        }
        var correction=new Vector3f();
        float half=4+margin;
        if(max.x<=-half || min.x>=half || min.y>=margin || max.y<=-8-margin || min.z>=half || max.z<=-half)return correction;
        float sideways=side<0?-half-max.x:half-min.x;
        float down=margin-min.y;
        if(Math.abs(sideways)<down)correction.x=sideways; else correction.y=down;
        return correction.rotate(rotation);
    }

    static void clear() {
        pads.clear();
        accessories.clear();
    }

    private static GripSurface.Pad pad(GeoGunModel model, String group, float rear) {
        return pads.computeIfAbsent(new Part(model,group,rear), key -> {
            int index = model.getIndex(group);
            if (index < 0) return Optional.empty();
            return Optional.ofNullable(GripSurface.buttPad(model::getBindGlobalTransform,
                    List.of(model.getBaseModel().bone(index)), rear));
        }).orElse(null);
    }

    static StockFit resolve(ItemStack stack, GeoGunModel model, Vector3f muzzle, float forward, float aim, GunHandling type) {
        var profile = ModelGrip.profile(stack);
        float rear = -Math.signum(forward);
        String standard = profile != null ? profile.stock() : null;
        if (standard == null) {
            for (String bone : List.of("oem_stock_standard","recoil_pad","buttstock","qiangtuo","stock","tuo")) {
                if (model.getIndex(bone) >= 0) { standard=bone; break; }
            }
        }
        var authored=WorkshopStock.spec(stack);
        if(standard==null&&authored==null)return null;
        var factoryPad=standard==null?null:pad(model,standard,rear);
        if(factoryPad==null&&authored==null)return null;
        var baseMount=model.getBindGlobalTransform("custom_stock_adapter");
        float span=factoryPad!=null?Math.abs(muzzle.z-factoryPad.point().z):baseMount!=null?Math.abs(muzzle.z-baseMount.m32()):0;
        if(span<.05f)return null;
        float scale = WeaponSizes.scale(stack,span,1);
        var section = factoryPad;
        var placement = new Matrix4f();
        String slider = null;
        float delta = 0;
        if (DraftMannequin.forStack(stack)==null && IClientItemExtensions.of(stack).getCustomRenderer() instanceof GeoGunRenderer renderer) {
            var def = renderer.resolveStockDefinition(stack);
            if (def != null && def.getUsesGunStock()) {
                String selected = def.getBone() != null && model.getIndex(def.getBone())>=0 ? def.getBone() : standard;
                var installed = pad(model, selected, rear);
                if (installed != null) section=installed;
                if (profile != null && selected.equals(profile.slidingStock()) && profile.sliderBone() != null
                        && model.getIndex(profile.sliderBone()) >= 0) {
                    slider = profile.sliderBone();
                    delta = -rear * profile.travel() * (1-aim);

                }
                var mount = model.getBindGlobalTransform("stock_pos");
                if (mount != null) placement.set(mount).mul(renderer.resolveAttachmentLocalTransform(stack,AttachmentType.STOCK))
                        .mul(new Matrix4f(mount).invert());
                placement.translate(0,0,delta/16);
            } else if (def != null) {
                var stock = renderer.resolveStockAttachmentRender(stack);
                var mount = model.getBindGlobalTransform("custom_stock_adapter");
                if (stock == null || mount == null) return null;
                var transform = new Matrix4f(mount).mul(((CommonGunPose.MountTransform)renderer).workshop$stockMount(stack,def));
                var mesh = stock.getModel();
                float localRear = Math.signum(new Matrix4f(transform).invert().transformDirection(new Vector3f(0,0,rear)).z);
                var padName=authored==null?"":authored.pad();
                var tip=accessories.computeIfAbsent(new Accessory(mesh,localRear,padName), k -> {
                    var tree=mesh.getBaseModel$superbwarfare();int padIndex=padName.isEmpty()?-1:tree.getIndex(padName);
                    return Optional.ofNullable(GripSurface.buttPad(mesh::getBindGlobalTransform,padIndex<0?List.of(tree.roots()):List.of(tree.bone(padIndex)),localRear));
                }).orElse(null);
                if(tip==null)return null;
                section=tip;placement.set(transform);
                if(authored!=null)placement.mul(StockExtensionView.padDelta(mesh,authored,StockExtensionView.phase(stack,authored)));
            }
        }
        if(section==null)return null;
        return new StockFit(placement.transformPosition(new Vector3f(section.point())),scale,slider,delta,section,placement);
    }
}

