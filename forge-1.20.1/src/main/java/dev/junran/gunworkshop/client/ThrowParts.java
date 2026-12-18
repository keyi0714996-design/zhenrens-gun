package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.renderer.BedrockModelRenderTypes;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.BedrockModelPOJO;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.util.*;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Two disjoint draws of the installed SBW asset. Never change the shared item model. */
public final class ThrowParts {
    private interface Part {
        void draw(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack);
    }
    private record Model(Part body, Part ring, Vector3f origin, Vector3f ringCenter, float scale, float yaw){}
    private static final Map<ResourceLocation,Model> models=new HashMap<>();
    public static final ResourceManagerReloadListener RELOAD=manager->models.clear();
    private static final int OVERLAY=OverlayTexture.NO_OVERLAY;
    private ThrowParts(){}

    static void draw(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light,
                     Vector3f grip, Quaternionf orientation, int side, Vector3f helper, float pull){
        if(stack.isEmpty())return;
        var model=models.computeIfAbsent(BuiltInRegistries.ITEM.getKey(stack.getItem()),ThrowParts::load);
        var rotation=new Quaternionf(orientation).rotateY(model.yaw*side);
        var base=new Vector3f(grip).sub(rotation.transform(new Vector3f(model.origin).mul(model.scale)));
        render(model.body,pose,buffers,light,stack,base,rotation,model.scale);
        if(helper==null||model.ring==null)return;
        // At zero pull both pieces have the exact same transform. End at the other palm.
        var target=new Vector3f(helper).sub(rotation.transform(new Vector3f(model.ringCenter).mul(model.scale)));
        render(model.ring,pose,buffers,light,stack,base.lerp(target,pull),rotation,model.scale);
    }
    private static void render(Part part,PoseStack pose,MultiBufferSource buffers,int light,ItemStack stack,
                               Vector3f at,Quaternionf rotation,float scale){
        pose.pushPose();
        try{
            pose.translate(at.x,at.y,at.z);
            pose.mulPose(rotation);
            pose.scale(scale,scale,scale);
            part.draw(pose,buffers,light,stack);
        }finally{pose.popPose();}
    }
    private static Vector3f units(float x,float y,float z){return new Vector3f(x,y,z).div(16);}
    private static Model load(ResourceLocation id){
        try{
            return switch(id.getPath()){
                case "m18_smoke_grenade" -> blocks(id,22,15,19,units(8,6.85f,8),units(7.25f,10,8.92f),.70f);
                case "rgo_grenade" -> blocks(id,47,19,25,units(8,8,8),units(7.44f,10.8f,9),.81f);
                case "hand_grenade","type_88_cluster_grenades" -> geometry(id,"item/");
                case "m84_stun_grenade","decoy_grenade" -> geometry(id,"projectile/");
                default -> throw new IllegalArgumentException("unknown item");
            };
        }catch(IOException|RuntimeException ex){
            com.mojang.logging.LogUtils.getLogger().warn("Using intact model for {}",id,ex);
            return new Model((p,b,l,s)->Minecraft.getInstance().getItemRenderer().renderStatic(s,
                    ItemDisplayContext.NONE,l,OVERLAY,p,b,Minecraft.getInstance().level,0),
                    null,new Vector3f(),null,.76f,0);
        }
    }
    private static void require(boolean ok){
        if(!ok)throw new IllegalArgumentException("unrecognized SBW geometry");
    }
    private static Model blocks(ResourceLocation id,int count,int start,int end,Vector3f origin,Vector3f center,float scale)throws IOException{
        var mc=Minecraft.getInstance();
        BlockModel model;
        try(var reader=mc.getResourceManager().openAsReader(id.withPath("models/item/"+id.getPath()+".json"))){
            model=BlockModel.fromStream(reader);
        }
        var elements=model.getElements();
        require(elements.size()==count);
        var body=new ArrayList<BakedQuad>();
        var ring=new ArrayList<BakedQuad>();
        var bakery=new FaceBakery();
        var atlas=mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        for(int i=0;i<count;i++){
            var element=elements.get(i);
            var quads=i>=start&&i<=end?ring:body;
            if(quads==ring)require(element.to.distance(element.from)<1.6f);
            for(var entry:element.faces.entrySet()){
                var face=entry.getValue();
                var texture=model.getMaterial(face.texture).texture();
                quads.add(bakery.bakeQuad(element.from,element.to,face,atlas.apply(texture),entry.getKey(),
                        BlockModelRotation.X0_Y0,element.rotation,element.shade,texture));
            }
        }
        return new Model(quads(body),quads(ring),origin,center,scale,1.22f);
    }
    private static Part quads(List<BakedQuad> quads){
        return (p,b,l,s)->Minecraft.getInstance().getItemRenderer().renderQuadList(p,
                b.getBuffer(Sheets.cutoutBlockSheet()),quads,s,l,OVERLAY);
    }
    private static Part bake(JsonObject json, ResourceLocation texture){
        var pojo=GunModelReloadListener.INSTANCE.getGson().fromJson(json,BedrockModelPOJO.class);
        var model=BakedBedrockModel.bake(pojo).createInstance();
        return (p,b,l,s)->model.renderToBuffer(p,b,RenderType.entityCutout(texture),
                BedrockModelRenderTypes.polyMeshCutout(texture),l,OVERLAY);
    }
    private static JsonArray bones(JsonObject json){
        return json.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
    }
    private static void split(JsonArray body, JsonArray ring, IntPredicate belongsToRing){
        for(int i=body.size()-1;i>=0;i--)(belongsToRing.test(i)?body:ring).remove(i);
        require(!body.isEmpty()&&!ring.isEmpty());
    }
    private static Model geometry(ResourceLocation id,String folder)throws IOException{
        var path="bedrock/"+folder+id.getPath();
        var texture=id.withPath("textures/"+path+".png");
        JsonObject body;
        try(var reader=Minecraft.getInstance().getResourceManager().openAsReader(id.withPath("models/"+path+".geo.json"))){
            body=JsonParser.parseReader(reader).getAsJsonObject();
        }
        if(id.getPath().equals("type_88_cluster_grenades"))
            return new Model(bake(body,texture),null,units(0,3.5f,0),null,.53f,0);
        var bones=bones(body);
        if(id.getPath().equals("hand_grenade")){
            require(bones.size()==2);
            var part=bones.get(1).getAsJsonObject();
            var mesh=part.getAsJsonObject("poly_mesh");
            var faces=mesh.getAsJsonArray("polys");
            require(mesh.getAsJsonArray("positions").size()==310&&faces.size()==488&&part.getAsJsonArray("cubes").size()==2);
            // SBW 11dcef11: the independent loop is the last connected component.
            // Preserve the original position, normal and UV indices, including shared UVs.
            for(int i=0;i<faces.size();i++)for(var vertex:faces.get(i).getAsJsonArray())
                require((vertex.getAsJsonArray().get(0).getAsInt()>=286)==(i>=464));
            part.remove("rotation");
            var ring=body.deepCopy();
            split(faces,bones(ring).get(1).getAsJsonObject().getAsJsonObject("poly_mesh").getAsJsonArray("polys"),i->i>=464);
            part.remove("cubes");
            return new Model(bake(body,texture),bake(ring,texture),new Vector3f(),units(-.85f,2.27f,-.87f),.93f,2.86f);
        }
        var cubes=bones.get(0).getAsJsonObject().getAsJsonArray("cubes");
        require(bones.size()==4&&cubes.size()==17);
        var ring=body.deepCopy();
        var rb=bones(ring);
        while(rb.size()>1)rb.remove(rb.size()-1);
        split(cubes,rb.get(0).getAsJsonObject().getAsJsonArray("cubes"),i->i==6||i>=11&&i<=14);
        return new Model(bake(body,texture),bake(ring,texture),units(0,7.4f,0),units(-.66f,9.87f,.92f),.76f,1.22f);
    }
}
