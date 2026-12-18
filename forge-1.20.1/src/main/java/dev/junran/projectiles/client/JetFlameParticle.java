package dev.junran.projectiles.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;

/** World-space eddies use the source plume's animation through its cooling tail. */
final class JetFlameParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float radius, spin;
    private final boolean surface;
    JetFlameParticle(ClientLevel level,double x,double y,double z,double dx,double dy,double dz,SpriteSet sprites,boolean surface) {
        super(level,x,y,z);
        this.sprites=sprites;
        this.surface=surface;
        xd=dx;yd=dy;zd=dz;
        friction=surface?.85f:.89f;
        hasPhysics=true;
        setSize(.065f,.065f);
        lifetime=(surface?20:14)+random.nextInt(7);
        radius=(surface?.54f:.63f)*(.85f+.3f*random.nextFloat());
        spin=(random.nextFloat()-.5f)*.095f;
        roll=oRoll=random.nextFloat()*Mth.TWO_PI;
        setSpriteFromAge(sprites);
        alpha=.86f;
    }
    @Override public void tick(){
        super.tick();
        if(removed)return;
        float t=(float)age/lifetime;
        yd+=t*(surface?.014:.01);
        oRoll=roll;roll+=spin;
        alpha=.86f*(1-(float)Mth.smoothstep(net.minecraft.util.Mth.clamp((t-.52f)/.48f,0,1)));
        setSpriteFromAge(sprites);
    }
    @Override public float getQuadSize(float partial) {
        float t=Math.min(1,(age+partial)/lifetime);
        return radius*(.44f+1.3f*(float)Math.sqrt(t));
    }
    @Override protected int getLightColor(float partial){
        int ambient=super.getLightColor(partial);
        int block=Math.max(ambient & 255,(int)(240*net.minecraft.util.Mth.clamp((.84f-(age+partial)/lifetime)/.32f,0,1)));
        return (ambient & ~255) | block;
    }
    @Override public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
}
