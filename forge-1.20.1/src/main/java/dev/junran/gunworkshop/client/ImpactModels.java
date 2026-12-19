package dev.junran.gunworkshop.client;

import dev.junran.gunworkshop.HoleRules;
import dev.junran.gunworkshop.ImpactGrid;
import dev.junran.gunworkshop.ImpactBounds;
import dev.junran.gunworkshop.ImpactPatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.*;
import net.minecraftforge.eventbus.api.IEventBus;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Only the chunk builder sees the cut. Inventory models and intact blocks use their original quads. */
public final class ImpactModels extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Surface> GRID=new ModelProperty<>();
    private static final ModelProperty<Integer> EXPOSED=new ModelProperty<>();
    private static final Direction[] SIDES=Direction.values();
    private static final Direction.Axis[] AXES=Direction.Axis.values();
    private record Key(BlockState state,ImpactGrid.Material material){}
    private record Panel(BakedQuad quad,TextureAtlasSprite fallback,boolean ownTint){}
    private static volatile Map<Key,Panel[]> panels=new ConcurrentHashMap<>();
    static void resetInteriors(){panels=new ConcurrentHashMap<>();}
    private static final Map<Long,Map<Long,Surface>> CHUNKS=new ConcurrentHashMap<>();
    private static volatile Level active;
    private ImpactModels(BakedModel original){super(original);}
    public static void register(IEventBus bus){
        FlightViewer.register();
        bus.addListener((net.minecraftforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new ImpactInteriors()));
        bus.addListener((ModelEvent.ModifyBakingResult e)->{
            resetInteriors();
            var wrappers=new IdentityHashMap<BakedModel,BakedModel>();
            e.getModels().replaceAll((key,model)->{
                if(!(key instanceof ModelResourceLocation id)||"inventory".equals(id.getVariant())||model==null||model.isCustomRenderer())return model;
                return wrappers.computeIfAbsent(model,ImpactModels::new);
            });
        });
        MinecraftForge.EVENT_BUS.addListener((ChunkEvent.Unload e)->{if(e.getLevel()==active)CHUNKS.remove(e.getChunk().getPos().toLong());});
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload e)->{if(e.getLevel()==active){active=null;CHUNKS.clear();resetInteriors();}});
    }
    private static long chunk(BlockPos p){return ChunkPos.asLong(p.getX()>>4,p.getZ()>>4);}
    public static void receive(Level world,ImpactPatch packet){
        if(!world.isClientSide||world!=Minecraft.getInstance().level||!world.dimension().location().equals(packet.dimension()))return;
        if(active!=world){CHUNKS.clear();active=world;}
        for(var entry:packet.entries()){
            var pos=BlockPos.of(entry.pos());long c=chunk(pos);
            if(entry.words().length==0){
                var map=CHUNKS.get(c);if(map==null)continue;
                map.remove(entry.pos());if(map.isEmpty())CHUNKS.remove(c);
            }else{
                var surface=new Surface(Block.stateById(entry.state()),BitSet.valueOf(entry.words()),ImpactGrid.Material.values()[entry.material()]);
                CHUNKS.computeIfAbsent(c,k->new ConcurrentHashMap<>()).put(entry.pos(),surface);
            }
            Minecraft.getInstance().levelRenderer.setBlocksDirty(pos.getX()-1,pos.getY()-1,pos.getZ()-1,pos.getX()+1,pos.getY()+1,pos.getZ()+1);
        }
    }
    private static final class Surface {
        final BlockState state;final BitSet removed;final ImpactGrid.Material material;final int open;final ImpactBounds bounds;
        private volatile List<ImpactGrid.Face> faces;
        Surface(BlockState state,BitSet removed,ImpactGrid.Material m){this.state=state;this.removed=removed;material=m;
            bounds=ImpactBounds.of(state);open=ImpactGrid.openSides(removed);
        }
        boolean opens(Direction d){return (open & 1<<(2*d.getAxis().ordinal()+(d.getAxisDirection().getStep()>0?1:0)))!=0;}
        List<ImpactGrid.Face> faces(){
            var result=faces;
            if(result==null){var list=new ArrayList<ImpactGrid.Face>();ImpactGrid.mesh(bounds.emptyCells(removed),list::add);faces=result=List.copyOf(list);}
            return result;
        }
    }
    /** Rechecked on particle tick, since the block mesh may arrive after the decal. */
    public static boolean suppressDecal(BlockPos pos,double x,double y,double z){
        var mc=Minecraft.getInstance();
        if(pos==null||mc.level==null||active!=mc.level||mc.player==null)return false;
        var scar=find(pos);
        // A dent elsewhere on the same block must not erase a later non-penetrating hit.
        if(scar==null||scar.state!=mc.level.getBlockState(pos))return false;
        int i=(int)Math.floor((x-pos.getX())*16),j=(int)Math.floor((y-pos.getY())*16),k=(int)Math.floor((z-pos.getZ())*16);
        return (i|j|k)>=0&&i<16&&j<16&&k<16&&scar.removed.get(ImpactGrid.index(i,j,k))
                &&!HoleRules.enabled(mc.player.getPersistentData().getCompound("JunranImpactRules"),HoleRules.DECALS);
    }
    private static Surface find(BlockPos pos){
        var map=CHUNKS.get(chunk(pos));return map==null?null:map.get(pos.asLong());
    }
    @Override public ModelData getModelData(BlockAndTintGetter level,BlockPos pos,BlockState state,ModelData parent){
        var data=super.getModelData(level,pos,state,parent);
        if(CHUNKS.isEmpty())return data;
        var scar=find(pos);
        if(scar!=null&&(scar.state!=state||scar.bounds==null))scar=null;
        // Find the solid face behind an opening. Minecraft would cull it against the original full block.
        int exposed=0;
        if(CHUNKS.containsKey(chunk(pos))||((pos.getX()+1)&15)<2||((pos.getZ()+1)&15)<2){
            for(Direction d:SIDES){
                var next=pos.relative(d);var neighbour=find(next);
                if(neighbour!=null&&neighbour.opens(d.getOpposite())&&neighbour.state==level.getBlockState(next)
                    &&!Block.shouldRenderFace(state,level,pos,d,next))exposed|=1<<d.ordinal();
            }
        }
        if(scar==null&&exposed==0)return data;
        var builder=data.derive();
        if(scar!=null)builder.with(GRID,scar);
        if(exposed!=0)builder.with(EXPOSED,exposed);
        return builder.build();
    }
    @Override public List<BakedQuad> getQuads(BlockState state,Direction side,RandomSource random,ModelData data,RenderType layer){
        List<BakedQuad> source=super.getQuads(state,side,random,data,layer);
        var cut=data.get(GRID);var exposed=side==null?data.get(EXPOSED):null;
        if(cut==null&&exposed==null||state==null)return source;
        var out=new ArrayList<BakedQuad>();
        append(source,cut,out);
        if(exposed!=null)for(Direction d:SIDES)if((exposed & 1<<d.ordinal())!=0)
            append(super.getQuads(state,d,random,data,layer),cut,out);
        // Recesses must be unculled even when their normal points at another solid block.
        if(side==null&&cut!=null){
            var walls=panels.computeIfAbsent(new Key(state,cut.material),ImpactModels::sample);
            for(var f:cut.faces())if(!cut.bounds.outer(f)){
                var normal=Direction.fromAxisAndDirection(AXES[f.axis()],f.sign()>0?Direction.AxisDirection.POSITIVE:Direction.AxisDirection.NEGATIVE);
                out.add(inner(f,normal,walls[normal.ordinal()],cut.material));
            }
        }
        return out;
    }
    private static void append(List<BakedQuad> source,Surface cut,List<BakedQuad> out){
        if(cut==null){out.addAll(source);return;}
        for(var quad:source){
            Direction d=quad.getDirection();int axis=d.getAxis().ordinal(),sign=d.getAxisDirection().getStep();
            if((cut.bounds==ImpactBounds.FULL&&!cut.opens(d))||!panelFace(quad,axis,sign,cut.bounds)){out.add(quad);continue;}
            for(var f:cut.faces())if(f.axis()==axis&&f.sign()==sign&&cut.bounds.outer(f))out.add(crop(quad,f,cut.bounds));
        }
    }
    private static boolean fullFace(BakedQuad q,int a,int sign){return panelFace(q,a,sign,ImpactBounds.FULL);}
    private static boolean panelFace(BakedQuad q,int a,int sign,ImpactBounds box){
        int[] v=q.getVertices();if(v.length!=32)return false;
        for(int i=0;i<32;i+=8)for(int j=0;j<3;j++){
            float p=Float.intBitsToFloat(v[i+j]);
            if(a==j?Math.abs(p-box.plane(a,sign)/16f)>.0001f:
                    Math.min(Math.abs(p-box.min(j)/16f),Math.abs(p-box.max(j)/16f))>.0001f)return false;
        }
        return true;
    }
    private static BakedQuad crop(BakedQuad q,ImpactGrid.Face f){return crop(q,f,ImpactBounds.FULL);}
    private static BakedQuad crop(BakedQuad q,ImpactGrid.Face f,ImpactBounds box){
        if(f.outer()&&f.u()==0&&f.endU()==16&&f.v()==0&&f.endV()==16)return q;
        int[] from=q.getVertices(),to=from.clone();int a=(f.axis()+1)%3,b=(f.axis()+2)%3;
        float midU=(box.min(a)+box.max(a))/32f,midV=(box.min(b)+box.max(b))/32f;
        for(int i=0;i<32;i+=8){
            float u=(Float.intBitsToFloat(from[i+a])<midU?f.u():f.endU())/16f;
            float v=(Float.intBitsToFloat(from[i+b])<midV?f.v():f.endV())/16f;
            to[i+a]=Float.floatToRawIntBits(u);to[i+b]=Float.floatToRawIntBits(v);
            // A door edge spans 3 texels, sometimes at 13..16. Interpolate in that quad's local domain.
            u=(u*16-box.min(a))/(box.max(a)-box.min(a));v=(v*16-box.min(b))/(box.max(b)-box.min(b));
            float s=0,t=0;
            for(int j=0;j<32;j+=8){
                float w=(Float.intBitsToFloat(from[j+a])<midU?1-u:u)*(Float.intBitsToFloat(from[j+b])<midV?1-v:v);
                s+=w*Float.intBitsToFloat(from[j+4]);t+=w*Float.intBitsToFloat(from[j+5]);
            }
            to[i+4]=Float.floatToRawIntBits(s);to[i+5]=Float.floatToRawIntBits(t);
        }
        return new BakedQuad(to,q.getTintIndex(),q.getDirection(),q.getSprite(),q.isShade(),q.hasAmbientOcclusion());
    }
    private static Panel[] sample(Key key){
        var sources=ImpactInteriors.resolve(key.state(),key.material());
        var result=new Panel[SIDES.length];
        var renderer=Minecraft.getInstance().getBlockRenderer();
        var random=RandomSource.create(0L);
        for(var d:SIDES){
            var state=sources.forAxis(d.getAxis());
            var model=renderer.getBlockModel(state);
            // No scar data, no re-entry into the geometry cache. Use the same variant for every face.
            if(model instanceof ImpactModels wrapper)model=wrapper.originalModel;
            BakedQuad face=null;
            try{
                random.setSeed(0L);
                face=select(model.getQuads(state,d,random,ModelData.EMPTY,null),d);
                if(face==null){
                    random.setSeed(0L);
                    face=select(model.getQuads(state,null,random,ModelData.EMPTY,null),d);
                }
            }catch(RuntimeException ex){
                // Some dynamic models require data from a live block entity even when used as a donor.
                com.mojang.logging.LogUtils.getLogger().debug("Impact face unavailable for {} {}",state,d,ex);
            }
            var sprite=face==null?model.getParticleIcon(ModelData.EMPTY):face.getSprite();
            if(sprite==null||sprite.contents().name().equals(net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation())){
                sprite=renderer.getBlockModel(key.state()).getParticleIcon(ModelData.EMPTY);
                face=null;
            }
            result[d.ordinal()]=new Panel(face,sprite,state.getBlock()==key.state().getBlock());
        }
        return result;
    }
    private static BakedQuad select(List<BakedQuad> faces,Direction normal){
        for(var q:faces)if(q.getDirection()==normal&&fullFace(q,normal.getAxis().ordinal(),normal.getAxisDirection().getStep()))return q;
        return null;
    }
    private static BakedQuad inner(ImpactGrid.Face f,Direction normal,Panel panel,ImpactGrid.Material material){
        int a=f.axis(),b=(a+1)%3,c=(a+2)%3;
        int depth=Math.min(f.plane(),16-f.plane());int brightness=(material==ImpactGrid.Material.METAL?238:208)-depth*9;
        var sprite=panel.fallback();
        if(panel.quad()!=null){
            // Project the actual rotated UVs onto this plane, not the whole sprite onto each small rectangle.
            var piece=crop(panel.quad(),f);
            var vertices=piece.getVertices();
            for(int i=0;i<32;i+=8){
                vertices[i+a]=Float.floatToRawIntBits(f.plane()/16f);
                int rgba=vertices[i+3],color=rgba&0xff000000;
                for(int shift=0;shift<24;shift+=8)color|=(((rgba>>>shift)&255)*brightness/255)<<shift;
                vertices[i+3]=color;
            }
            return new BakedQuad(vertices,panel.ownTint()?piece.getTintIndex():-1,normal,sprite,true,false);
        }
        int[] raw=new int[32];
        for(int i=0;i<4;i++){
            int k=f.sign()>0?i:(4-i)%4,off=i*8;
            float u=(k==1||k==2?f.endU():f.u())/16f,v=(k>=2?f.endV():f.v())/16f;
            raw[off+a]=Float.floatToRawIntBits(f.plane()/16f);raw[off+b]=Float.floatToRawIntBits(u);raw[off+c]=Float.floatToRawIntBits(v);
            raw[off+3]=0xff000000|brightness*0x10101;
            raw[off+4]=Float.floatToRawIntBits(sprite.getU0()+(sprite.getU1()-sprite.getU0())*(a==0?v:u));
            raw[off+5]=Float.floatToRawIntBits(sprite.getV0()+(sprite.getV1()-sprite.getV0())*(a==0?1-u:1-v));
            raw[off+7]=((127*f.sign())&255)<<(a*8);
        }
        return new BakedQuad(raw,-1,normal,sprite,true,false);
    }
}
