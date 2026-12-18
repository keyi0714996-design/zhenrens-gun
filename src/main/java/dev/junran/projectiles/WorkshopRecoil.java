package dev.junran.projectiles;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class WorkshopRecoil {
    private static final String BACKUP = "junran_gun_workshop_recoil_backup";
    private static final String[] PROPS = {"RecoilX", "RecoilY", "Recoil", "RecoilForce"};

    public static boolean disabled(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains(BACKUP);
    }
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gunworkshop").then(Commands.literal("recoil")
            .then(Commands.argument("enabled", BoolArgumentType.bool()).executes(ctx -> {
                var player = ctx.getSource().getPlayerOrException();
                var stack = player.getMainHandItem();
                if (SpearProfiles.forGun(BuiltInRegistries.ITEM.getKey(stack.getItem())) == null) {
                    ctx.getSource().sendFailure(Component.translatable("junran_gun_workshop.recoil.unsupported"));
                    return 0;
                }
                boolean enabled = BoolArgumentType.getBool(ctx, "enabled");
                if (enabled == disabled(stack)) {
                    var data = GunData.from(stack);
                    String raw = data.propertyOverrideString.get();
                    var props = raw.isBlank() ? new JsonObject() : JsonParser.parseString(raw).getAsJsonObject();
                    var prev = enabled ? JsonParser.parseString(stack.get(DataComponents.CUSTOM_DATA).copyTag().getString(BACKUP)).getAsJsonObject() : new JsonObject();
                    for (String key : PROPS) {
                        if (enabled) {
                            if (prev.has(key)) props.add(key, prev.get(key));
                            else props.remove(key);
                        } else {
                            if (props.has(key)) prev.add(key, props.get(key));
                            props.addProperty(key, 0);
                        }
                    }
                    CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
                        if (enabled) tag.remove(BACKUP);
                        else tag.putString(BACKUP, prev.toString());
                    });
                    data.propertyOverrideString.set(props.toString());
                    data.invalidateProperties();
                    player.getInventory().setChanged();
                }
                player.displayClientMessage(Component.translatable("junran_gun_workshop.recoil." + enabled), true);
                return 1;
            }))));
    }
}
