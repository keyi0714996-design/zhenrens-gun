package dev.junran.projectiles.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;

final class SmokePuff extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final float size, opacity, spin;
    SmokePuff(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites) {
        super(level,x,y,z);
        this.sprites=sprites;
        xd=dx; yd=dy; zd=dz;
        friction=.988f;
        hasPhysics=true;
        setSize(.16f,.16f);
        lifetime=24+random.nextInt(23);
        size=.48f+random.nextFloat()*.57f;
        opacity=.45f+random.nextFloat()*.24f;
        spin=(random.nextFloat()-.5f)*.037f;
        roll=oRoll=random.nextFloat()*6.28f;
        float tint=random.nextFloat();
        setColor(.33f+tint*.23f,.52f+tint*.21f,.105f+tint*.08f);
        alpha=0; setSpriteFromAge(sprites);
    }
    @Override public void tick() {
        super.tick();
        if (removed) return;
        oRoll=roll; roll+=spin;
        float t=(float)age/lifetime;
        alpha=opacity*Math.min(1,t*6)*Mth.clamp((1-t)*2.25f,0,1);
        setSpriteFromAge(sprites);
    }
    @Override public float getQuadSize(float partial) { return size*(.42f+.95f*((age+partial)/lifetime)); }
    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
}
