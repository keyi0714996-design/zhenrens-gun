package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.renderer.gun.MuzzleParticles;
import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import dev.junran.gunworkshop.bridge.SmokeRecipe;
import net.minecraft.resources.ResourceLocation;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

public final class SourceSmokeLayers {
    private SourceSmokeLayers(){}
    public static SmokeRecipe recipe(DefaultGunResource r){var m=r.getModel();return m==null?null:SmokeRecipe.of(m.model);}
    public static void layers(boolean first,MuzzleParticles nativeFx,DefaultGunResource r,boolean smoke,boolean sparks,double distance,
                              Function1<? super ResourceLocation,Unit> emit){
        var art=WeaponMuzzleArt.find(r);
        if(art!=null&&art.spec().smoke.mode!=dev.junran.gunworkshop.studio.StudioEffectArt.Mode.INHERIT){var c=art.spec().smoke;nativeFx.layers(r,smoke,sparks,distance,id->{
            if(id.equals(nativeFx.getTail()))return Unit.INSTANCE;
            if(id.equals(nativeFx.getSmoke()))return c.mode==dev.junran.gunworkshop.studio.StudioEffectArt.Mode.CUSTOM&&c.view.shows(first)?emit.invoke(art.smokeEffect()):Unit.INSTANCE;
            return emit.invoke(id);});return;}
        var recipe=recipe(r);
        if(recipe==null){nativeFx.layers(r,smoke,sparks,distance,emit);return;}
        nativeFx.layers(r,smoke,sparks,distance,id->{
            if(!id.equals(nativeFx.getSmoke()))return emit.invoke(id);
            var replacement=first?recipe.first():recipe.third();
            return replacement==null?Unit.INSTANCE:emit.invoke(replacement);
        });
    }
}
