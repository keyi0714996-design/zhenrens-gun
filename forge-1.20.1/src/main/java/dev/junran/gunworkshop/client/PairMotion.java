package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.DualPistols;
import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/** Both views and the detached magazine read the same per-hand visual clock.
 * Nothing here changes when SBW charges a round or finishes an action. */
public final class PairMotion {
    private PairMotion(){}
    public static final float RELEASE=dev.junran.gunworkshop.MagazineReload.RELEASE;
    public static float phase(Player player,InteractionHand hand,float partial){
        // An action's time must not change when the opposite hand fires or seats its magazine.
        var mc=net.minecraft.client.Minecraft.getInstance();
        float continuous=player==mc.player&&mc.options.getCameraType().isFirstPerson()?ReloadViewClock.phase(player,hand,partial,true):-1;
        return continuous>=0?continuous:DualPistols.magazinePhase(player.getItemInHand(hand),partial);
    }
    public static float window(float t,float a,float b,float c,float d){
        return DualPistols.ease(t,a,b)*(1-DualPistols.ease(t,c,d));
    }
    public static float wrist(float t){return window(t,.049f,.105f,.179f,.362f);}
    public static float down(float t){return window(t,.222f,.426f,.711f,.986f);}
    // The box seats off screen. Let the arm rise directly from that event and
    // reach the grip before authority releases the last couple of timer ticks.
    public static float viewDown(float t){return window(t,.222f,.426f,dev.junran.gunworkshop.MagazineReload.PAIR_SEAT,.912f);}
    public static float runArm(float t,boolean lead){
        // Both start and finish at the same endpoints even on a quick stop/start.
        return Mth.clamp(t+(lead?.62f:-.62f)*t*(1-t),0,1);
    }
}
