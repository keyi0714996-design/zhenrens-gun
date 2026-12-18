package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.junran.gunworkshop.CrematorPack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import java.io.IOException;

/** Refract only the visible jet envelope. The scene is captured before its colour passes are flushed. */
final class FlameHaze extends RenderType {
    private static ShaderInstance shader;
    private static TextureTarget scene;
    private static final int[] viewport=new int[4];
    private static final RenderType MATERIAL=create("cremator_heat_state",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,2048,false,false,
            CompositeState.builder().setShaderState(new ShaderStateShard(()->shader)).setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));
    private static final RenderType HAZE=new FlameHaze();
    private FlameHaze() {
        super("cremator_heat",DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,2048,false,false,
            ()->{MATERIAL.setupRenderState();capture();},MATERIAL::clearRenderState);
    }
    static void reload(RegisterShadersEvent event) throws IOException {
        if(scene!=null){scene.destroyBuffers();scene=null;}
        event.registerShader(new ShaderInstance(event.getResourceProvider(),CrematorPack.id("cremator_heat"),DefaultVertexFormat.NEW_ENTITY),s->shader=s);
    }
    private static void capture() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        int x=viewport[0],y=viewport[1],width=viewport[2],height=viewport[3];
        if(width<=0 || height<=0)return;
        int draw=GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING),read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try{
            if(scene==null)scene=new TextureTarget(width,height,false,Minecraft.ON_OSX);
            else if(scene.width!=width || scene.height!=height)scene.resize(width,height,Minecraft.ON_OSX);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,draw);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,scene.frameBufferId);
            GL30.glBlitFramebuffer(x,y,x+width,y+height,0,0,width,height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
        }finally{
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,draw);GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
            RenderSystem.viewport(x,y,width,height);
        }
        RenderSystem.setShaderTexture(0,scene.getColorTextureId());
    }
    static void draw(PoseStack pose,Matrix4f muzzle,MultiBufferSource buffers,double time,float length,float strength) {
        if(shader==null)return;
        pose.pushPose();pose.mulPoseMatrix(muzzle);
        var out=buffers.getBuffer(HAZE);
        float phase=(float)(time%4)/4;
        for(int axis=0;axis<2;axis++)for(int i=0;i<8;i++){
            for(int corner=0;corner<4;corner++){
                float t=(i+(corner>=2?1:0))/8f;
                float radius=.025f+t*Math.min(length*.115f,.62f);
                float side=(corner==0 || corner==3?-1:1)*radius;
                out.vertex(pose.last().pose(),axis==0?side:0,.039f+(axis==0?0:side),t*length)
                    .color(phase,0f,0f,strength).uv(t,(corner==0 || corner==3)?0:1)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,1,0).endVertex();
            }
        }
        pose.popPose();
    }
}
