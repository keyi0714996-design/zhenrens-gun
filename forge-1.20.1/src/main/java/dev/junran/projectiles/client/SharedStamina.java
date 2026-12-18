package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.atsuishio.superbwarfare.init.ModKeyMappings;
import dev.junran.gunworkshop.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;

/** Only the local ParCool owner can spend. Recovery, exhaustion and network
 * replication stay with ParCool's ActionProcessor. No server-side second debit. */
public final class SharedStamina {
    private SharedStamina(){}
    // One workshop point always costs 20 native units. ParCool 3.4's default
    // capacity is 2000; capacity modifiers must only change the reserve.
    public static final double UNITS_PER_POINT=20;
    public enum Action {
        DIVE(WorkshopOptions.DIVE_COST), BASH(WorkshopOptions.BASH_COST), MELEE(WorkshopOptions.MELEE_COST),
        PEEK(WorkshopOptions.PEEK_COST), CRAWL(WorkshopOptions.CRAWL_COST);
        final ForgeConfigSpec.DoubleValue cost;
        Action(ForgeConfigSpec.DoubleValue cost){this.cost=cost;}
    }
    // Link the optional capability only inside Api. The public Stamina wrapper is
    // recreated on every lookup; the capability identity is stable for recovery.
    private static final class Api {
        static Object pool(LocalPlayer player){
            return com.alrex.parcool.ParCool.isActive() ? com.alrex.parcool.common.capability.IStamina.get(player) : null;
        }
        static boolean infinite(LocalPlayer p){
            var a=com.alrex.parcool.common.capability.Parkourability.get(p);
            return p.isSpectator() || p.hasEffect(com.alrex.parcool.api.Effects.INEXHAUSTIBLE.get())
                    || a!=null && a.getActionInfo().isStaminaInfinite(p.isCreative());
        }
        static double max(Object s){return ((com.alrex.parcool.common.capability.IStamina)s).getActualMaxStamina();}
        static double value(Object s){return ((com.alrex.parcool.common.capability.IStamina)s).get();}
        static boolean exhausted(Object s){return ((com.alrex.parcool.common.capability.IStamina)s).isExhausted();}
        static void consume(Object s,double units){
            double total=units+remainder;
            int whole=(int)total;
            if(whole>0)((com.alrex.parcool.common.capability.IStamina)s).consume(whole);
            remainder=total-whole;
        }
    }
    private static double remainder;
    private static boolean unavailable,linked,diving,bashing,melee;
    private static java.lang.ref.WeakReference<LocalPlayer> owner=new java.lang.ref.WeakReference<>(null);
    private static int tick;
    private static double weight(ItemStack stack,double fallback){
        if(stack.isEmpty())return 0;
        if(BallisticShields.isShield(stack))return WorkshopOptions.SHIELD_WEIGHT.get();
        if(stack.getItem() instanceof GunItem){
            // The resolved SBW property already includes the installed attachment modifiers.
            double actual=GunData.from(stack).get(GunProp.WEIGHT);
            return Double.isFinite(actual)?net.minecraft.util.Mth.clamp(actual,0,50):fallback;
        }
        return fallback;
    }
    private static final class Worn {
        static double load(LocalPlayer player){
            var inventory=top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).orElse(null);
            if(inventory==null)return 0;
            double sum=0;
            for(var slot:inventory.getCurios().entrySet()){
                var contents=slot.getValue().getStacks();
                for(int i=0;i<contents.getSlots();i++)
                    sum+=weight(contents.getStackInSlot(i),slot.getKey().equals("back")?WorkshopOptions.BACK_WEIGHT.get():WorkshopOptions.ACCESSORY_WEIGHT.get());
            }
            return sum;
        }
    }
    public static double loadFactor(LocalPlayer p){
        double scale=WorkshopOptions.LOAD_COST.get();
        if(!WorkshopOptions.PARCOOL.get()||scale==0)return 1;
        double total=weight(p.getMainHandItem(),0)+weight(p.getOffhandItem(),0);
        for(var s:p.getArmorSlots())total+=weight(s,WorkshopOptions.ARMOR_WEIGHT.get());
        if(ModList.get().isLoaded("curios"))total+=Worn.load(p);
        return 1+Math.min(1,total*scale/100);
    }
    public static double sway(LocalPlayer p){
        if(!linked||owner.get()!=p||!WorkshopOptions.PARCOOL.get())return 1;
        double fatigue=net.minecraft.util.Mth.clamp(ClientEventHandler.stamina*.01,0,1);
        return 1+fatigue*fatigue*WorkshopOptions.FATIGUE_SWAY.get()*(ClientEventHandler.breath?.25:1);
    }
    private static Object pool(LocalPlayer player){
        if(unavailable||player==null||!WorkshopOptions.PARCOOL.get()||!FastRun.available())return null;
        return Api.pool(player);
    }
    private static void fallback(Throwable e){
        unavailable=true;
        com.mojang.logging.LogUtils.getLogger().warn("Shared stamina unavailable; restoring SBW stamina",e);
    }
    // Four ticks of effort per isolated confirmation. Overlapping intervals on a hand
    // merge, rather than charging once per round or per projectile.
    private static final class Burst {
        net.minecraft.resources.ResourceLocation id;
        int first,last;
        double rate,impulse;
        boolean deployed;
    }
    private static final Burst[] bursts={new Burst(),new Burst()};
    private static java.lang.ref.WeakReference<LocalPlayer> payer=new java.lang.ref.WeakReference<>(null);
    private static double blocked,thrown;
    private static float raised,draw;
    private static int drawSlot=-1;
    private static final double[] recent=new double[20];
    private static int lastDebit=-1;
    private static void resetEffort(){
        raised=draw=0;drawSlot=-1;lastDebit=-1;java.util.Arrays.fill(recent,0);
    }
    private static void clearCosts(){
        payer.clear();blocked=thrown=0;for(var b:bursts)b.id=null;
    }
    private static boolean payments(LocalPlayer p){
        if(p!=Minecraft.getInstance().player||!p.isAlive()||p.isSpectator()||!WorkshopOptions.PARCOOL.get())return false;
        if(payer.get()!=p){clearCosts();payer=new java.lang.ref.WeakReference<>(p);}
        return true;
    }
    public static void block(net.minecraft.world.entity.player.Player player,float points){
        if(player instanceof LocalPlayer p&&points>0&&Float.isFinite(points)&&payments(p))
            blocked+=points*WorkshopOptions.BLOCK_COST.get();
    }
    public static void thrown(LocalPlayer p,int mode,int level){
        if(payments(p))thrown+=WorkshopOptions.THROW_COST.get()*ThrowGesture.effort(mode,level);
    }
    public static void shot(LocalPlayer p,boolean off,net.minecraft.resources.ResourceLocation id){
        if(!payments(p)||!WorkshopOptions.SHOT_STAMINA.get())return;
        boolean deployed=com.atsuishio.superbwarfare.event.DeployedWeaponHandler.isDeployed(p);
        var stack=deployed?com.atsuishio.superbwarfare.data.gun.ActiveGun.stackOf(p):off?p.getOffhandItem():p.getMainHandItem();
        if(!net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id))
            stack=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id).getDefaultInstance();
        if(!(stack.getItem() instanceof GunItem))return;
        var effort=FireRates.resolve(stack);
        if(effort.bow())return; // paid while drawing, including cancelled draws
        var b=bursts[off?1:0];int now=p.tickCount;
        if(id.equals(b.id)&&now==b.last)return;
        if(!id.equals(b.id)||now<b.last||now-b.last>4){b.first=now;b.impulse=0;}
        b.id=id;b.last=now;b.deployed=deployed;
        b.rate=effort.rate();b.impulse+=effort.impulse();
    }
    static double fireFactor(boolean prone,boolean crouch,boolean moving,boolean run,boolean aiming,boolean deployed,int age){
        double stance=prone?WorkshopOptions.FIRE_PRONE.get():crouch?WorkshopOptions.FIRE_CROUCH.get():1;
        double motion=run?WorkshopOptions.FIRE_RUN.get():moving?WorkshopOptions.FIRE_MOVE.get():1;
        double effort=1+WorkshopOptions.FIRE_FATIGUE.get()*net.minecraft.util.Mth.clamp((age-40)/160.,0,1);
        return stance*motion*effort*(aiming?WorkshopOptions.FIRE_AIM.get():1)*(deployed?WorkshopOptions.FIRE_REST.get():1);
    }
    private static double firingDue(LocalPlayer p){
        if(payer.get()!=p)return 0;
        double peak=0,extra=0;
        for(var b:bursts){
            if(b.id==null)continue;
            if(!WorkshopOptions.SHOT_STAMINA.get()||tick<b.last||tick-b.last>4){b.id=null;continue;}
            if(tick==b.first)continue; // start charging on the following tick
            boolean moving=p.getDeltaMovement().horizontalDistanceSqr()>.0001||Math.hypot(p.getX()-p.xo,p.getZ()-p.zo)>.01;
            boolean aim=ClientEventHandler.zoom||DualPistols.paired(p)&&DualPistols.focused(p);
            double due=(b.rate/20+b.impulse)*fireFactor(WorkshopProne.prone(p),p.isCrouching(),moving,FastRun.active(p),aim,b.deployed,tick-b.first);
            b.impulse=0;
            extra=Math.min(peak,due);
            peak=Math.max(peak,due);
        }
        // A shared body pays once for a tick of work. Only the lesser concurrent
        // stream adds effort; the equipment load is already counted separately.
        return (peak+extra*.25)*WorkshopOptions.FIRE_MULTIPLIER.get();
    }
    private static boolean aiming(LocalPlayer p){
        return p!=null&&Minecraft.getInstance().screen==null&&p.isAlive()
                &&(ClientEventHandler.zoom||DualPistols.paired(p)&&DualPistols.focused(p))
                &&GunHandling.heldStack(p).getItem() instanceof GunItem;
    }
    private static double handling(LocalPlayer p){
        boolean aim=aiming(p);
        float old=raised;
        raised=net.minecraft.util.Mth.clamp(raised+(aim?.25f:-.25f),0,1);
        var stack=GunHandling.heldStack(p);
        if(!(stack.getItem() instanceof GunItem)||Minecraft.getInstance().screen!=null){
            draw=0;drawSlot=-1;return 0;
        }
        boolean bow=GunHandling.nativeBow(stack)||GunHandling.worldFamily(stack)==GunHandling.BOW;
        float progress=bow?dev.junran.gunworkshop.client.StudioBowInput.progress(p,stack,GunData.from(stack),1):-1;
        if(progress<0){draw=0;drawSlot=-1;if(bow||raised<=old)return 0;}
        var effort=FireRates.resolve(stack);
        double due;
        if(bow){
            int slot=p.getInventory().selected;
            if(slot!=drawSlot){drawSlot=slot;draw=0;}
            // Integrate the actual draw distance once. Holding a limited draw
            // still costs effort, but less than holding the full animation.
            due=effort.rate()*(.55*Math.max(0,progress-draw)+.52*progress/20);
            draw=progress;
        }else due=effort.rate()*.18*(raised-old);
        return due*fireFactor(WorkshopProne.prone(p),p.isCrouching(),p.getDeltaMovement().horizontalDistanceSqr()>.0001,
                FastRun.active(p),aim,com.atsuishio.superbwarfare.event.DeployedWeaponHandler.isDeployed(p),0);
    }
    // A single impulse can spend more than 1/20 of the limit. Retain a real
    // one-second budget instead of flattening heavy shots into automatic fire.
    private static double capped(double due){
        double limit=WorkshopOptions.FIRE_LIMIT.get();
        if(lastDebit<0||tick-lastDebit>=20||tick<lastDebit)java.util.Arrays.fill(recent,0);
        else for(int n=lastDebit+1;n<=tick;n++)recent[n%20]=0;
        lastDebit=tick;
        double used=0;for(double v:recent)used+=v;
        double paid=limit==0?due:Math.min(due,Math.max(0,limit-used));
        recent[tick%20]=paid;
        return paid;
    }
    public static boolean allows(Action action){
        try{
            var s=pool(Minecraft.getInstance().player);
            return s==null||action.cost.get()==0||Api.infinite(Minecraft.getInstance().player)
                ||(!Api.exhausted(s)&&Api.value(s)>0);
        }catch(LinkageError e){fallback(e);return true;}
    }
    private static boolean holdingBreath(Minecraft mc){
        return ClientEventHandler.breath && ClientEventHandler.zoom && ModKeyMappings.BREATH.isDown()
                && mc.screen==null && mc.player!=null && mc.player.isAlive() && !mc.isPaused();
    }
    public static double recoveryRate(){
        if(!holdingBreath(Minecraft.getInstance()))return 1;
        return WorkshopOptions.BREATH_DRAIN.get()>0?0:WorkshopOptions.BREATH_RECOVERY.get()*.01;
    }
    // Only the current owner's ordinary tick gain, never payments, refills or cooldowns.
    public static double naturalRecovery(Object tickingPool,double amount){
        double rate=recoveryRate();
        if(WorkshopOptions.SHOT_STAMINA.get()&&aiming(Minecraft.getInstance().player))
            rate*=WorkshopOptions.AIM_RECOVERY.get()*.01;
        if(rate==1 || amount<=0)return amount;
        try{
            return pool(Minecraft.getInstance().player)==tickingPool ? amount*rate : amount;
        }catch(LinkageError e){fallback(e);return amount;}
    }
    public static boolean update(){
        var mc=Minecraft.getInstance();var p=mc.player;
        if(mc.isPaused())return linked;
        try{
            var s=pool(p);
            if(s!=null&&p.isAlive()){
                double max=Api.max(s);
                if(max>0&&Double.isFinite(max)){
                    if(owner.get()!=p){
                        owner=new java.lang.ref.WeakReference<>(p);tick=-1;remainder=0;
                        diving=bashing=melee=false;resetEffort();
                    }
                    if(tick==p.tickCount)return linked;
                    tick=p.tickCount;
                    boolean dive=WorkshopProne.diveWeight(p,1)>0;
                    boolean bash=ShieldBash.motion(p,0)!=null;
                    boolean strike=ClientEventHandler.isGunMeleeActive(GunHandling.heldStack(p));
                    boolean free=Api.infinite(p);
                    if(free||p.isSpectator()||payer.get()!=p)clearCosts();
                    double fire=0;
                    if(!free&&!p.isSpectator()&&WorkshopOptions.SHOT_STAMINA.get())fire=firingDue(p)+handling(p);
                    else {resetEffort();for(var b:bursts)b.id=null;}
                    double cost=blocked+thrown;blocked=thrown=0;
                    if(dive&&!diving)cost+=Action.DIVE.cost.get();
                    if(bash&&!bashing)cost+=Action.BASH.cost.get();
                    if(strike&&!melee&&!bash)cost+=Action.MELEE.cost.get();
                    diving=dive;bashing=bash;melee=strike;
                    if(!ModKeyMappings.BREATH.isDown()||!ClientEventHandler.zoom||mc.screen!=null)ClientEventHandler.breath=false;
                    cost+=Math.abs(TacticalPeek.sample(p,1))*Action.PEEK.cost.get();
                    if(!dive&&!ParkourBridge.active(p)&&WorkshopProne.prone(p)&&p.onGround()
                            &&(ProneTurn.moved(p)||(p.xxa!=0||p.zza!=0)&&p.getDeltaMovement().horizontalDistanceSqr()>1e-6))
                        cost+=Action.CRAWL.cost.get();
                    double breath=holdingBreath(mc)&&!p.isSpectator()?WorkshopOptions.BREATH_DRAIN.get()/20:0;
                    if(!free&&(fire>0||cost>0||breath>0)&&!Api.exhausted(s)){
                        double load=fire>0||cost>0?loadFactor(p):1;
                        double debit=breath+cost*load+(fire>0?capped(fire*load):0);
                        if(debit>0)Api.consume(s,UNITS_PER_POINT*debit);
                    }
                    double ratio=free?1:net.minecraft.util.Mth.clamp(Api.value(s)/max,0,1);
                    // SBW's meter runs backwards: 0 = rested, 100 = empty.
                    ClientEventHandler.stamina=(float)((1-ratio)*100);
                    ClientEventHandler.exhaustion=!free&&(Api.exhausted(s)||ratio==0);
                    if(ClientEventHandler.exhaustion)ClientEventHandler.breath=false;
                    // Keep SBW's native fade ready even when switching back mid-recovery.
                    // Running and shooting can drain this pool without holding breath.
                    ClientEventHandler.switchTime=ratio<1||ClientEventHandler.breath||ClientEventHandler.exhaustion
                            ?Math.min(5,ClientEventHandler.switchTime+.65)
                            :Math.max(0,ClientEventHandler.switchTime-.15);
                    linked=true;
                    return true;
                }
            }
        }catch(LinkageError e){fallback(e);}
        clearCosts();
        if(linked){
            linked=false;owner.clear();ClientEventHandler.switchTime=0;
            ClientEventHandler.stamina=0;ClientEventHandler.exhaustion=false;ClientEventHandler.breath=false;
        }
        return false;
    }
}
