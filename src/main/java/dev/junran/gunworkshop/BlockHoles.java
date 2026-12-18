package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.api.event.ProjectileHitEvent;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.*;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class BlockHoles {
    private BlockHoles(){}
    private static final String RELEASE="1.1.0-beta.7";
    private static final class WorldOption extends net.minecraft.world.level.saveddata.SavedData{
        boolean enabled=true;
        static final Factory<WorldOption> FACTORY=new Factory<>(WorldOption::new,(tag,provider)->{
            var option=new WorldOption();if(tag.contains("Enabled"))option.enabled=tag.getBoolean("Enabled");return option;
        },null);
        @Override public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag,net.minecraft.core.HolderLookup.Provider provider){
            tag.putBoolean("Enabled",enabled);return tag;
        }
    }
    private static WorldOption option(net.minecraft.server.MinecraftServer server){
        return server.overworld().getDataStorage().computeIfAbsent(WorldOption.FACTORY,"junran_block_holes");
    }
    private static int backend; // 0 absent, 1 incompatible, 2 ready
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    public static void register(IEventBus bus){
        HoleRules.register(bus);
        var mod=ModList.get().getModContainerById("visceral_block_holes");
        if(mod.isPresent()){
            backend=1;
            if(RELEASE.equals(mod.get().getModInfo().getVersion().toString()))try{
                BlockHoleBackend.prepare();backend=2;
            }catch(ReflectiveOperationException|LinkageError|RuntimeException e){LOG.warn("BLOCK-HOLES compatibility unavailable",e);}
        }
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,BlockHoles::onHit);
        bus.addListener((RegisterPayloadHandlersEvent event)->{
            var reg=event.registrar("1");
            reg.playToServer(Request.ID,Request.CODEC,(msg,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p))return;
                if((msg.action==0 || msg.action==1) && backend==2 && editable(p)){
                    var opt=option(p.server);if(opt.enabled!=(msg.action==1)){
                        opt.enabled=msg.action==1;opt.setDirty();p.server.getPlayerList().getPlayers().forEach(BlockHoles::sync);return;
                    }
                }
                sync(p);
            });
            reg.playToClient(State.ID,State.CODEC,(msg,ctx)->ctx.player().getPersistentData().putInt("JunranHoleUi",msg.flags));
        });
    }
    public static boolean ready(){return backend==2;}
    static boolean editable(ServerPlayer p){return p.hasPermissions(2) || p.server.isSingleplayerOwner(p.getGameProfile());}
    private static void sync(ServerPlayer p){
        PacketDistributor.sendToPlayer(p,new State(8|backend|(option(p.server).enabled?4:0)|(editable(p)?16:0)));
    }
    public record Request(int action) implements CustomPacketPayload{
        static final Type<Request> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:holes_request"));
        static final StreamCodec<ByteBuf,Request> CODEC=ByteBufCodecs.VAR_INT.map(Request::new,Request::action);
        public Type<Request> type(){return ID;}
    }
    public record State(int flags) implements CustomPacketPayload{
        static final Type<State> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:holes_state"));
        static final StreamCodec<ByteBuf,State> CODEC=ByteBufCodecs.VAR_INT.map(State::new,State::flags);
        public Type<State> type(){return ID;}
    }
    private static boolean standard(ProjectileEntity p){
        return p.getType()==com.atsuishio.superbwarfare.init.ModEntities.PROJECTILE.get() && p.getExplosionRadius()<=0 && p.getExplosionDamage()<=0 && p.getFireLevel()==0;
    }
    private static void onHit(ProjectileHitEvent.HitBlock e){
        var p=e.getProjectile();if(!(p.level() instanceof ServerLevel level))return;
        impact(level,p,e.getPos(),e.getState(),e.getHitVec());
    }
    public static void impact(ServerLevel level,net.minecraft.world.entity.projectile.Projectile p,BlockPos pos,BlockState state,net.minecraft.world.phys.Vec3 hit){
        if(backend!=2||!option(level.getServer()).enabled)return;
        var mark=p.getPersistentData().getCompound(HoleRules.MARK);String gun=mark.getString("Gun"),ammo=mark.getString("Ammo"),mount=mark.getString("Mount");
        var src=p.getOwner();if(mount.isEmpty()&&src instanceof com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity v)mount=HoleRules.mount(v);
        boolean ordinary=p instanceof dev.junran.gunworkshop.bridge.ImportedBullet || p instanceof ProjectileEntity std&&standard(std);
        if(gun.isEmpty()&&p instanceof ProjectileEntity std)gun=java.util.Objects.toString(std.getGunItemId(),"");
        if(p instanceof dev.junran.projectiles.WorkshopSpear spear && ammo.isEmpty()){
            var id=spear.ammoId();var profile=dev.junran.projectiles.SpearProfiles.get(id);if(profile!=null&&profile.gun()!=null){gun=profile.gun().toString();var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(profile.gun());
            if(item instanceof com.atsuishio.superbwarfare.item.gun.GunItem){var choices=com.atsuishio.superbwarfare.data.gun.GunData.from(item.getDefaultInstance()).get(com.atsuishio.superbwarfare.data.gun.GunProp.AMMO_CONSUMER);for(int i=0;i<choices.size();i++)if(choices.get(i).isAmmoItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id).getDefaultInstance())){ammo=HoleRules.key(gun,choices.get(i),i);break;}}}}
        if(!ordinary&&gun.isEmpty()&&mount.isEmpty())return;
        var scale=HoleRules.scale(HoleRules.world(level).values,mount,gun,ammo,ordinary);if(scale<=0)return;
        ServerPlayer owner=src instanceof ServerPlayer sp?sp:mark.hasUUID("Player")?level.getServer().getPlayerList().getPlayer(mark.getUUID("Player")):null;
        if(owner==null&&src instanceof com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity v&&v.getControllingPassenger() instanceof ServerPlayer driver)owner=driver;
        if(owner==null){if(mount.isEmpty()||mark.hasUUID("Player"))return;owner=net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);}
        if(level.getBlockState(pos)!=state||!owner.mayBuild()||!level.mayInteract(owner,pos)||!level.getWorldBorder().isWithinBounds(pos)||state.hasBlockEntity()||state.getRenderShape()!=RenderShape.MODEL||!state.getFluidState().isEmpty()||state.getDestroySpeed(level,pos)<0)return;
        if(NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level,pos,state,owner)).isCanceled())return;
        BlockHoleBackend.impact(level,pos,state,hit,p,scale);
    }
    public static ClipContext trace(ProjectileEntity p,ClipContext original){
        if(backend!=2 || !(p.level() instanceof ServerLevel level) || !BlockHoleBackend.active(level))return original;
        return new ClipContext(original.getFrom(),original.getTo(),ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,p){
            @Override public VoxelShape getBlockShape(BlockState state,BlockGetter world,BlockPos pos){
                return BlockHoleBackend.remaining(level,pos,original.getBlockShape(state,world,pos));
            }
        };
    }
}
