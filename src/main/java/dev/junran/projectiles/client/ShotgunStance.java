package dev.junran.projectiles.client;

import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

final class ShotgunStance {
    enum Shape { PUMP, SLENDER, SHORT, HEAVY }
    private ShotgunStance(){}
    static Shape of(ItemStack stack){
        String original=PackBridge.source(stack);
        return select(original==null?BuiltInRegistries.ITEM.getKey(stack.getItem()).toString():original);
    }
    static float length(Shape shape){return switch(shape){
        case PUMP -> 30f;
        case SLENDER -> 28.5f;
        case SHORT -> 21.5f;
        case HEAVY -> 28f;
    };}
    static Shape select(String id) {
        return switch(id) {
            case "superbwarfare:aa_12","tacz:aa12","helldiver2:sg225_breaker","helldiver2:sg225ie_breaker","zeta:sg225sp",
                 "suffuse:gen12","suffuse:qba221","gz:sasg_12","gz:tactical_sasg_12k" -> Shape.HEAVY;
            case "tacz:db_long","hamster:m1887","hamster:auto5","hamster:coltm1878db" -> Shape.SLENDER;
            case "tacz:db_short","hamster:m1887_hc","hamster:one_barrel" -> Shape.SHORT;
            default -> Shape.PUMP;
        };
    }
}
