package dev.junran.gunworkshop;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

/** Ordinary sprint and ParCool FastRun have distinct input policies on both sides. */
public final class FastRun {
    private FastRun(){}
    private static final boolean PRESENT=ModList.get().getModContainerById("parcool")
            .filter(m->m.getModInfo().getVersion().toString().startsWith("3.4.3.")).isPresent();
    public static boolean available(){return PRESENT;}
    public static boolean active(LivingEntity actor){
        return PRESENT && actor instanceof Player p && p.isAlive()&&!p.isRemoved()&&!p.isPassenger()&&!p.isSpectator()&&Api.running(p);
    }
    public static boolean sliding(LivingEntity actor){
        return PRESENT && actor instanceof Player p && p.isAlive()&&!p.isRemoved()&&!p.isPassenger()&&!p.isSpectator()&&Api.sliding(p);
    }
    public static boolean climbing(LivingEntity actor){
        return PRESENT && actor instanceof Player p && p.isAlive()&&!p.isRemoved()&&!p.isPassenger()&&!p.isSpectator()
                && Api.climbing(p);
    }
    private static final class Api {
        static boolean climbing(Player p){
            var ability=com.alrex.parcool.common.capability.Parkourability.get(p);
            if(ability==null)return false;
            var hang=ability.get(com.alrex.parcool.common.action.impl.HangDown.class);
            var climb=ability.get(com.alrex.parcool.common.action.impl.ClimbUp.class);
            return hang!=null&&hang.isDoing()||climb!=null&&climb.isDoing();
        }
        static boolean sliding(Player p){
            var ability=com.alrex.parcool.common.capability.Parkourability.get(p);
            if(ability==null)return false;
            var slide=ability.get(com.alrex.parcool.common.action.impl.Slide.class);
            return slide!=null&&slide.isDoing();
        }
        static boolean running(Player p){
            var ability=com.alrex.parcool.common.capability.Parkourability.get(p);
            if(ability==null)return false;
            var run=ability.get(com.alrex.parcool.common.action.impl.FastRun.class);
            return run!=null&&run.isDoing();
        }
    }
}
