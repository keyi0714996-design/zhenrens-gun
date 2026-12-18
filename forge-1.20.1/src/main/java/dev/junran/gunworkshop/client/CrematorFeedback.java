package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Entity;

/** Audio follows the actor; view kick follows one valve opening, not shot or particle count. */
public final class CrematorFeedback {
    private static ClientLevel world;
    private static int actor=-1;private static long from=-100,until=-100;
    private static final Map<Integer,Roar> loops=new HashMap<>();private static long starts,stops,pulses;
    public static long[] diagnostics(){return new long[]{starts,stops,pulses};}
    private static long lastWave=Long.MIN_VALUE;private static boolean turning,pulseTurn;
    public static void liftFinger(){if(!pulseTurn)turning=false;}
    public static double turnScale(double x,double y,double dt){
        var mc=Minecraft.getInstance();
        if(!turning||mc.level==null||mc.level!=world||mc.player==null||mc.getCameraEntity()!=mc.player||mc.screen!=null
                ||mc.player.getId()!=actor||world.getGameTime()>=until+(pulseTurn?0:4)||!CrematorPack.isGun(mc.player.getMainHandItem())
                ||(!pulseTurn&&!mc.options.keyAttack.isDown()))return 1;
        double length=Math.hypot(x,y)*.15;
        double cap=200*net.minecraft.util.Mth.clamp(dt,0,.10);
        if(length<1.e-9||cap<=0)return 1;
        // Preserve fine tracking. Only a fast sweep approaches the heavy-weapon speed limit.
        return cap*Math.tanh(length/cap)/length;
    }
    private static SoundEvent sound(String s){return SoundEvent.createVariableRangeEvent(CrematorPack.id("cremator."+s));}
    private static void one(ClientLevel w,Entity e,String name,float gain){w.playLocalSound(e.getX(),e.getEyeY()-.4,e.getZ(),sound(name),SoundSource.PLAYERS,gain,1f,false);}
    static void accept(ClientLevel w,CrematorJet.Wave s){
        if(world!=w){loops.values().forEach(Roar::halt);loops.clear();actor=-1;until=from=-100;world=w;turning=false;lastWave=Long.MIN_VALUE;}
        var e=w.getEntity(s.actor());if(e==null)return;long now=w.getGameTime();
        if(e==Minecraft.getInstance().player){if(s.first()||actor!=s.actor()||now>until+2)from=now;actor=s.actor();until=now+2;
            turning=true;lastWave=s.tick();pulseTurn=!s.continuous();}
        if(!s.continuous()){if(s.first()){one(w,e,"pulse",.95f);pulses++;}return;}
        var loop=loops.get(s.actor());if(loop==null||loop.isStopped()){one(w,e,"start",.8f);loop=new Roar(w,e);loops.put(s.actor(),loop);Minecraft.getInstance().getSoundManager().play(loop);starts++;}
        loop.last=now;loop.lastServerTick=s.tick();
    }
    static void close(ClientLevel w,int actorId,long lastServerTick){
        if(world==w&&actor==actorId&&lastWave==lastServerTick)turning=false;
        var loop=loops.get(actorId);
        if(loop!=null && loop.level==w && lastServerTick>=loop.lastServerTick)loop.finish(!loop.owner.isRemoved());
    }
    public static float lift(float partial){var mc=Minecraft.getInstance();if(mc.level!=world||mc.player==null||mc.player.getId()!=actor || mc.screen!=null)return 0;
        double now=world.getGameTime()+partial;return ease((now-from)/2.3)*ease(1-(now-until)/3.2);}
    private static float ease(double x){float t=(float)net.minecraft.util.Mth.clamp(x,0,1);return t*t*(3-2*t);}
    private static final class Roar extends AbstractTickableSoundInstance {
        final ClientLevel level;final Entity owner;long last,lastServerTick;
        Roar(ClientLevel w,Entity e){super(sound("loop"),SoundSource.PLAYERS,SoundInstance.createUnseededRandom());level=w;owner=e;looping=true;delay=0;volume=.85f;last=w.getGameTime();position();}
        void position(){x=owner.getX();y=owner.getEyeY()-.4;z=owner.getZ();}void halt(){stop();}
        void finish(boolean audible){stop();if(loops.remove(owner.getId(),this)&&audible){one(level,owner,"end",.72f);stops++;}}
        public void tick(){if(isStopped())return;position();boolean same=Minecraft.getInstance().level==level&&!owner.isRemoved();if(!same||level.getGameTime()-last>6)finish(same);}
    }
}
