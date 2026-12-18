package dev.junran.gunworkshop.client;

import net.minecraft.client.player.LocalPlayer;

/** Identity of the item the native editor actually opened, including the dual-hand choice. */
public interface EditorBinding {
    boolean workshop$matches(LocalPlayer player);
}
