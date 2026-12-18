package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import dev.junran.gunworkshop.CrematorPack;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;

public final class CrematorFlame extends SimplePreparableReloadListener<java.util.Optional<FlameClip>> {
    private static final ShaderInstance[] shaders=new ShaderInstance[3];
    private static final RenderType[] passes=new RenderType[3];
    private static FlameClip clip;
    public static void register(net.neoforged.bus.api.IEventBus bus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CrematorEquipment::editor);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CrematorPlume::render);
        if(net.neoforged.fml.ModList.get().isLoaded("photon")){
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e)->PhotonCremator.tick());
        }
        bus.addListener((RegisterClientReloadListenersEvent e)->e.registerReloadListener(new CrematorFlame()));
        bus.addListener((RegisterShadersEvent event)->{
            try { registerShaders(event); }
            catch(IOException failure) { throw new java.io.UncheckedIOException("Cremator flame shaders",failure); }
        });
    }
    private static void registerShaders(RegisterShadersEvent event) throws IOException {
        FlameHaze.reload(event);
        ReviewedCremator.reload(event);
        for(int i=0;i<3;i++){
            final int phase=i;
            event.registerShader(new ShaderInstance(event.getResourceProvider(),CrematorPack.id("flame_"+i+"_0"),DefaultVertexFormat.NEW_ENTITY),
                shader->shaders[phase]=shader);
        }
    }
    @Override protected java.util.Optional<FlameClip> prepare(ResourceManager manager, ProfilerFiller profiler) {
        try { return java.util.Optional.of(FlameClip.load(manager)); }
        catch(IOException e) { LogUtils.getLogger().error("Unable to load Cremator flame",e);return java.util.Optional.empty(); }
    }
    @Override protected void apply(java.util.Optional<FlameClip> loaded,ResourceManager manager,ProfilerFiller profiler) {
        clip=loaded.orElse(null);
    }
    private static final String[] TEXTURES={"fire_hdr","fire_glow_hdr","spark_hdr"};

    static RenderType material(int pass){
        if(clip==null || shaders[pass]==null)return null;
        if(passes[pass]==null)passes[pass]=FxType.make(TEXTURES[pass],pass);
        return passes[pass];
    }
    static void moving(PoseStack pose,VertexConsumer out,int pass,double phase,float opacity){
        clipFrame(pose,out,pass,30+phase%(clip.frames().length-30),pass==1?opacity*.55f:opacity);
    }
    private static void clipFrame(PoseStack pose,VertexConsumer out,int pass,double clock,float opacity) {
        int count=clip.frames().length;
        double play=clock<count?clock:30+(clock-count)%(count-30);
        int index=(int)play;
        float blend=(float)Math.max(0,(play-(count-6))/6);
        layer(pose,out,clip.frames()[index],pass,opacity*(1-blend));
        if(blend>0)layer(pose,out,clip.frames()[24+index-(count-6)],pass,opacity*blend);
    }
    private static void layer(PoseStack pose,VertexConsumer out,FlameClip.Frame frame,int pass,float alpha) {
        drawExpanded(pass==2?frame.sparks():frame.fire(),pose,out,alpha,LightTexture.FULL_BRIGHT,pass==1?1.25f:1);
    }
    static void drawExpanded(FlameClip.Mesh mesh,PoseStack pose,VertexConsumer out,float opacity,int light,float expand){
        float[] v=mesh.vertices();int[] ids=mesh.indices();PoseStack.Pose p=pose.last();
        for(int i=0;i<ids.length;i+=3){
            int a=ids[i]*9,b=ids[i+1]*9,c=ids[i+2]*9;
            float ax=v[b]-v[a],ay=v[b+1]-v[a+1],az=v[b+2]-v[a+2],bx=v[c]-v[a],by=v[c+1]-v[a+1],bz=v[c+2]-v[a+2];
            float nx=ay*bz-az*by,ny=az*bx-ax*bz,nz=ax*by-ay*bx,len=(float)Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(len<1e-12f)continue;nx/=len;ny/=len;nz/=len;
            float cx=0,cy=0,cz=0;
            if(expand!=1){int start=(i/6)*6;for(int q=0;q<6;q++){int j=ids[start+q]*9;cx+=v[j]/6;cy+=v[j+1]/6;cz+=v[j+2]/6;}}
            for(int k=0;k<4;k++){
                int j=ids[i+Math.min(k,2)]*9;
                float red=v[j+5],green=v[j+6],bl=v[j+7];
                out.addVertex(p,cx+(v[j]-cx)*expand,cy+(v[j+1]-cy)*expand,cz+(v[j+2]-cz)*expand).setColor(red,green,bl,v[j+8]*opacity).setUv(v[j+3],v[j+4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p,nx,ny,nz);
            }
        }
    }
    private static final class FxType extends RenderType {
        private FxType(){super("unused",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,256,false,true,()->{},()->{});}
        static RenderType make(String texture,int phase) {
            return create("junran_flame_"+phase,DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,262144,false,true,
                CompositeState.builder().setShaderState(new ShaderStateShard(()->shaders[phase]))
                .setTextureState(MultiTextureStateShard.builder().add(CrematorPack.id("textures/fx/"+texture+".png"),true,false)
                    .add(CrematorPack.id("textures/fx/agx_lut.png"),true,false).build())
                .setTransparencyState(phase==1?LIGHTNING_TRANSPARENCY:TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
        }
    }
}
