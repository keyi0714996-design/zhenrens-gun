package dev.junran.gunworkshop.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Orientation last sent by LocalPlayer.sendPosition, before the next movement tick. */
@Mixin(LocalPlayer.class)
public interface ReportedView {
    @Accessor("yRotLast") float workshop$reportedYaw();
    @Accessor("xRotLast") float workshop$reportedPitch();
}
