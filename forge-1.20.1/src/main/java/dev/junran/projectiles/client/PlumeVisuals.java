package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.particle.CustomSmokeOption;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Same outlet distribution and sprite animation as the M18, with a shorter tail for spear rounds. */
public final class PlumeVisuals {
    public static void emit(Vec3 outlet,int rgb,long age,int duration,boolean toxic,double radius) {
        var mc=Minecraft.getInstance();
        if(mc.level==null)return;
        double distance=mc.gameRenderer.getMainCamera().getPosition().distanceTo(outlet);
        if(distance>192)return;
        var random=mc.level.random;
        int budget=distance<=64 ? 8 : distance<=128 ? 5 : 3;
        budget=Math.max(1,budget/(1+mc.options.particles().get().getId()));
        float cutoff=Math.min(50f,duration*.3f);
        float fade=Mth.clamp((duration-age)/cutoff,0f,1f);
        var smoke=new CustomSmokeOption(((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f);
        for(int i=0;i<budget;i++) {
            if(random.nextFloat()>fade)continue;
            var particle=mc.particleEngine.createParticle(smoke,
                outlet.x+.075*random.nextGaussian(),outlet.y+.01*random.nextGaussian(),outlet.z+.075*random.nextGaussian(),
                .08*random.nextGaussian(),.08*random.nextGaussian(),.08*random.nextGaussian());
            if(particle!=null)particle.setLifetime(Math.min(particle.getLifetime(),(int)(duration-age+20)*2));
        }
    }
}
