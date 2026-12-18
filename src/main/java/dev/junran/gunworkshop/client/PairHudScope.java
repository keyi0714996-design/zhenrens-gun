package dev.junran.gunworkshop.client;
import net.minecraft.world.entity.player.Player;
public interface PairHudScope {
    void workshop$left(Player p); void workshop$closeLeft(); void workshop$closeRight();
    String workshop$ammo(com.atsuishio.superbwarfare.data.gun.GunData gun,Player p);
    String workshop$reserve(com.atsuishio.superbwarfare.data.gun.GunData gun,Player p);
}
