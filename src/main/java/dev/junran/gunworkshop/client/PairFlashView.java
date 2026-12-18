package dev.junran.gunworkshop.client;
import com.atsuishio.superbwarfare.client.renderer.gun.MuzzleFlashRenderer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class PairFlashView {
    public record Key(boolean off,Object barrel){}
    private static ItemStack confirmed;
    public static boolean accepting(ItemStack s){return confirmed==s;}
    public static void record(Player p,ItemStack s){var prev=confirmed;confirmed=s;try{MuzzleFlashRenderer.INSTANCE.recordShot(p,s);}finally{confirmed=prev;}}
}
