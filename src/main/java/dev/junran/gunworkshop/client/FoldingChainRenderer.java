package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.resource.model.ProjectileModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.AmmoStrip;
import dev.junran.gunworkshop.GunWorkshop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

public final class FoldingChainRenderer extends BlockEntityWithoutLevelRenderer {
    private static final Mesh LINK=new Mesh("chain_link","junran_gun_workshop:textures/item/cowboy_leatherwork.png");
    private static final Mesh ROUND=new Mesh("chain_round","superbwarfare:textures/bedrock/gun/trachelium.png");
    private FoldingChainRenderer(Minecraft mc){super(mc.getBlockEntityRenderDispatcher(),mc.getEntityModels());}

    public static void register(RegisterClientExtensionsEvent event){
        var extension=new IClientItemExtensions(){
            private FoldingChainRenderer renderer;
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){
                if(renderer==null)renderer=new FoldingChainRenderer(Minecraft.getInstance());
                return renderer;
            }
        };
        event.registerItem(extension,GunWorkshop.CHAIN.get());
        for(var legacy:GunWorkshop.STRIPS)event.registerItem(extension,legacy.get());
    }

    private static final class Mesh {
        final ResourceLocation path,texture;
        BakedBedrockModel source;
        BakedModelInstance instance;
        Mesh(String path,String texture){
            this.path=ResourceLocation.parse("junran_gun_workshop:models/bedrock/projectile/"+path+".geo.json");
            this.texture=ResourceLocation.parse(texture);
        }
        void render(PoseStack pose,MultiBufferSource buffers,int light,int overlay){
            render(pose,buffers,light,overlay,-1);
        }
        void render(PoseStack pose,MultiBufferSource buffers,int light,int overlay,int color){
            var model=ProjectileModelReloadListener.INSTANCE.getModel(path);
            if(model==null)return;
            if(model!=source){instance=model.createInstance();source=model;}
            instance.renderToBuffer(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),light,overlay,((color>>16)&255)/255f,((color>>8)&255)/255f,(color&255)/255f,1f);
        }
    }

    @Override public void renderByItem(ItemStack stack,ItemDisplayContext context,PoseStack pose,
            MultiBufferSource buffers,int light,int overlay){
        pose.pushPose();
        pose.translate(.5,.5,.5);
        pose.mulPose(Axis.XP.rotationDegrees(-55));
        pose.scale(2.8f,2.8f,2.8f);
        var slots=AmmoStrip.contents(stack);
        draw(pose,buffers,light,overlay,.15f,dev.junran.gunworkshop.MagazineContents.mask(slots),AmmoStrip.shells(slots));
        pose.popPose();
    }

    static void drawRound(PoseStack pose,MultiBufferSource buffers,int light){ROUND.render(pose,buffers,light,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);}

    /** A six-link open chain curls into a ring without changing its link spacing. */
    public static void draw(PoseStack pose,MultiBufferSource buffers,int light,int overlay,
                            float fold,int occupied,int shells){
        double turn=fold*Math.PI/3;
        double pitch=.84/16;
        double radius=turn<.001 ? 0 : pitch/(2*Math.sin(turn/2));
        double meanY=0;
        for(int i=0;i<6;i++)meanY+=radius*(1-Math.cos((i-2.5)*turn))/6;
        for(int i=0;i<6;i++){
            double angle=(i-2.5)*turn;
            double x=radius==0 ? (i-2.5)*pitch : radius*Math.sin(angle);
            double y=radius*(1-Math.cos(angle))-meanY;
            pose.pushPose();
            pose.translate(x,y,0);
            pose.mulPose(Axis.ZP.rotation((float)angle));
            LINK.render(pose,buffers,light,overlay);
            if((occupied&(1<<i))!=0){
                pose.translate(0,0,.055);
                pose.mulPose(Axis.YP.rotationDegrees(180));
                ROUND.render(pose,buffers,light,overlay,(shells & (1<<i))==0?-1:0xffcc8863);
            }
            pose.popPose();
        }
    }
}
