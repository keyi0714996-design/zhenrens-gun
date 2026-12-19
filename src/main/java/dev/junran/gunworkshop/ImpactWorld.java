package dev.junran.gunworkshop;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.network.PacketDistributor;

/** One store per dimension. Never replace a real block or load a chunk to heal a hole. */
final class ImpactWorld extends SavedData {
    static final int MAX_BLOCKS=8192, HEAL_TICKS=20*180;
    private final Map<Long,Map<Long,Scar>> chunks=new HashMap<>();
    private final Map<Long,Set<Long>> changes=new HashMap<>();
    private int size;
    private static final Map<ServerLevel,ImpactWorld> ACTIVE=new WeakHashMap<>();
    static ImpactWorld get(ServerLevel l){
        return ACTIVE.computeIfAbsent(l,w->w.getDataStorage().computeIfAbsent(new SavedData.Factory<>(ImpactWorld::new,(tag,lookup)->load(tag),null),"zhenren_impacts"));
    }
    static void replaced(ServerLevel l,BlockPos pos,BlockState state){
        ImpactWorld data=ACTIVE.get(l);
        if(data!=null&&data.size!=0)data.at(pos,state);
    }
    private static long chunk(BlockPos pos){return ChunkPos.asLong(pos.getX()>>4,pos.getZ()>>4);}
    private static final class Solid extends ArrayVoxelShape {
        private static final double[] GRID=java.util.stream.IntStream.rangeClosed(0,16).mapToDouble(n->n/16d).toArray();
        Solid(BitSetDiscreteVoxelShape cells){super(cells,GRID,GRID,GRID);}
    }
    static final class Scar {
        final BlockState state;final BitSet mask;final long time;final ImpactGrid.Material material;
        final ImpactBounds bounds;
        private VoxelShape shape;
        Scar(BlockState state,BitSet mask,long time,ImpactGrid.Material material){this(state,mask,time,material,ImpactBounds.of(state));}
        Scar(BlockState state,BitSet mask,long time,ImpactGrid.Material material,ImpactBounds bounds){
            this.state=state;this.mask=mask;this.time=time;this.material=material;this.bounds=bounds;
        }
        VoxelShape remaining(){
            if(shape==null){
                var cells=new BitSetDiscreteVoxelShape(16,16,16);
                var empty=bounds.emptyCells(mask);
                for(int i=empty.nextClearBit(0);i<4096;i=empty.nextClearBit(i+1))cells.fill(i&15,(i>>4)&15,i>>8);
                shape=new Solid(cells);
            }
            return shape;
        }
    }
    boolean empty(){return size==0;}
    Scar at(BlockPos pos,BlockState current){
        var map=chunks.get(chunk(pos));if(map==null)return null;
        var scar=map.get(pos.asLong());
        if(scar!=null&&scar.state!=current){
            if(ImpactBounds.sameDoor(scar.state,current)){
                var to=ImpactBounds.of(current);
                if(to!=null){
                    var moved=new Scar(current,scar.bounds.turn(scar.mask,to),scar.time,scar.material,to);
                    if(put(pos,moved))return moved;
                }
            }
            remove(pos);return null;
        }
        return scar;
    }
    private void changed(long chunk,long key){changes.computeIfAbsent(chunk,k->new HashSet<>()).add(key);setDirty();}
    private void remove(BlockPos pos){
        long c=chunk(pos),key=pos.asLong();var map=chunks.get(c);
        if(map!=null&&map.remove(key)!=null){size--;changed(c,key);if(map.isEmpty())chunks.remove(c);}
    }
    boolean put(BlockPos pos,Scar scar){
        long c=chunk(pos),key=pos.asLong();
        if(scar.bounds==null||scar.mask.cardinality()>scar.bounds.limit())return false;
        if(scar.bounds!=ImpactBounds.FULL)for(int i=scar.mask.nextSetBit(0);i>=0;i=scar.mask.nextSetBit(i+1))
            if(!scar.bounds.contains(i))return false;
        if(size>=MAX_BLOCKS&&!chunks.getOrDefault(c,Map.of()).containsKey(key))return false;
        if(chunks.computeIfAbsent(c,k->new HashMap<>()).put(key,scar)==null)size++;
        changed(c,key);return true;
    }
    private static ImpactWorld load(CompoundTag root){
        var data=new ImpactWorld();
        for(var entry:root.getList("Cuts",Tag.TAG_COMPOUND)){
            var n=(CompoundTag)entry;var bits=n.getLongArray("Grid");
            if(bits.length==0||bits.length>64)continue;
            var pos=BlockPos.of(n.getLong("Pos"));
            var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),n.getCompound("State"));
            if(state.isAir()||state.hasBlockEntity())continue;
            var id=n.getInt("Material");var materials=ImpactGrid.Material.values();
            if(id<0||id>=materials.length)continue;
            if(data.size>=MAX_BLOCKS)break;
            data.put(pos,new Scar(state,BitSet.valueOf(bits),n.getLong("Time"),materials[id]));
        }
        data.changes.clear();data.setDirty(false);return data;
    }
    @Override public CompoundTag save(CompoundTag root,net.minecraft.core.HolderLookup.Provider lookup){
        var list=new ListTag();
        chunks.values().forEach(map->map.forEach((pos,s)->{
            var n=new CompoundTag();n.putLong("Pos",pos);n.putLong("Time",s.time);n.put("State",NbtUtils.writeBlockState(s.state));
            n.putLongArray("Grid",s.mask.toLongArray());n.putInt("Material",s.material.ordinal());list.add(n);
        }));root.put("Cuts",list);return root;
    }
    void watch(ServerPlayer player,ChunkPos pos){
        var map=chunks.get(pos.toLong());if(map==null)return;
        send(player.serverLevel(),pos.toLong(),List.of(player),new HashSet<>(map.keySet()));
    }
    void tick(ServerLevel l){
        if(size>0&&l.getGameTime()%40==0&&!HoleRules.keep(l)){
            var expired=new ArrayList<BlockPos>();long cutoff=l.getGameTime()-HEAL_TICKS;
            chunks.values().forEach(map->map.forEach((key,s)->{if(s.time<=cutoff)expired.add(BlockPos.of(key));}));
            expired.forEach(this::remove);
        }
        if(changes.isEmpty())return;
        var pending=new HashMap<>(changes);changes.clear();
        pending.forEach((c,keys)->send(l,c,l.getChunkSource().chunkMap.getPlayers(new ChunkPos(c),false),keys));
    }
    private void send(ServerLevel l,long c,List<ServerPlayer> viewers,Set<Long> keys){
        if(viewers.isEmpty())return;
        var batch=new ArrayList<ImpactPatch.Entry>();
        for(long key:keys){
            var pos=BlockPos.of(key);var s=chunks.getOrDefault(c,Map.of()).get(key);
            if(s!=null&&l.hasChunkAt(pos))s=at(pos,l.getBlockState(pos));
            batch.add(s==null?new ImpactPatch.Entry(key,0,0,new long[0]):
                new ImpactPatch.Entry(key,Block.getId(s.state),s.material.ordinal(),s.mask.toLongArray()));
            if(batch.size()==ImpactPatch.MAX){flush(l,viewers,batch);batch.clear();}
        }
        if(!batch.isEmpty())flush(l,viewers,batch);
    }
    private void flush(ServerLevel l,List<ServerPlayer> viewers,List<ImpactPatch.Entry> entries){
        var packet=new ImpactPatch(l.dimension().location(),List.copyOf(entries));
        viewers.forEach(p->PacketDistributor.sendToPlayer(p,packet));
    }
}
