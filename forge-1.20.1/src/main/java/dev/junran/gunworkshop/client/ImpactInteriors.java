package dev.junran.gunworkshop.client;

import com.google.gson.*;
import com.mojang.logging.LogUtils;
import dev.junran.gunworkshop.ImpactGrid.Material;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.RotatedPillarBlock.AXIS;

/** Material sources only. The world block and its data are never replaced. */
final class ImpactInteriors extends SimpleJsonResourceReloadListener {
    record Rule(Block side, Block end, Axis axis) {}
    record Sources(BlockState side, BlockState end, Axis axis) {
        BlockState forAxis(Axis normal) { return normal == axis ? end : side; }
    }
    private static volatile Map<ResourceLocation,Rule> rules=Map.of();
    ImpactInteriors(){super(new Gson(),"workshop_impact_interiors");}

    @Override protected void apply(Map<ResourceLocation,JsonElement> entries, ResourceManager manager, ProfilerFiller profiler){
        Map<ResourceLocation,Rule> next=new HashMap<>();
        entries.forEach((id,json)->{
            try {
                var data=json.getAsJsonObject();
                var side=block(data.get("side"));
                var end=data.has("end")?block(data.get("end")):side;
                Axis axis=data.has("axis")?Axis.valueOf(data.get("axis").getAsString().toUpperCase(Locale.ROOT)):null;
                next.put(id,new Rule(side,end,axis));
            } catch(RuntimeException ex) {
                LogUtils.getLogger().warn("Invalid impact interior for {}, using automatic model selection",id,ex);
            }
        });
        rules=Map.copyOf(next);
        ImpactModels.resetInteriors();
    }
    private static Block block(JsonElement value){
        var id=Objects.requireNonNull(ResourceLocation.tryParse(value.getAsString()));
        return BuiltInRegistries.BLOCK.getOptional(id).filter(b->b!=Blocks.AIR).orElseThrow();
    }
    private static BlockState orient(Block block,Axis axis){
        var state=block.defaultBlockState();
        return state.hasProperty(AXIS)?state.setValue(AXIS,axis):state;
    }
    private static Sources both(BlockState state,Axis axis){return new Sources(state,state,axis);}

    static Sources resolve(BlockState state, Material material){
        var name=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path=name.getPath();
        boolean boards=state.is(BlockTags.PLANKS)||path.endsWith("_planks")||state.is(Blocks.BAMBOO_MOSAIC);
        Axis axis=state.hasProperty(AXIS)?state.getValue(AXIS):boards?Axis.X:Axis.Y;
        var custom=rules.get(name);
        if(custom!=null){
            if(custom.axis()!=null)axis=custom.axis();
            return new Sources(orient(custom.side(),axis),orient(custom.end(),axis),axis);
        }
        if(state.getBlock() instanceof DoorBlock){
            if(state.is(Blocks.IRON_DOOR))return both(Blocks.IRON_BLOCK.defaultBlockState(),axis);
            if(material==Material.TIMBER&&path.endsWith("_door")){
                var planks=name.withPath(path.substring(0,path.length()-5)+"_planks");
                return both(BuiltInRegistries.BLOCK.getOptional(planks).orElse(Blocks.OAK_PLANKS).defaultBlockState(),axis);
            }
        }
        if(material==Material.TIMBER){
            // The axe table handles registered non-standard stripping pairs without simulating a use event.
            BlockState stripped=null;
            if(state.hasProperty(AXIS)){
                try { stripped=AxeItem.getAxeStrippingState(state); }
                catch(IllegalArgumentException badPair){
                    LogUtils.getLogger().debug("Stripped block for {} cannot inherit its axis",name,badPair);
                }
            }
            var wood=woodSources(path,boards,state.getBlock(),stripped==null?null:stripped.getBlock(),
                candidate->BuiltInRegistries.BLOCK.getOptional(name.withPath(candidate)).filter(b->b!=Blocks.AIR).orElse(null));
            return new Sources(wood.side()==state.getBlock()?state:orient(wood.side(),axis),
                wood.end()==state.getBlock()?state:orient(wood.end(),axis),axis);
        }
        if(material==Material.EARTH&&(state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.PODZOL)
                ||state.is(Blocks.MYCELIUM)||state.is(Blocks.DIRT_PATH)))return both(Blocks.DIRT.defaultBlockState(),axis);
        if(material==Material.MASONRY){
            if(state.is(Blocks.STONE_BRICKS)||state.is(Blocks.CRACKED_STONE_BRICKS)||state.is(Blocks.MOSSY_STONE_BRICKS))
                return both(Blocks.STONE.defaultBlockState(),axis);
            if(state.is(Blocks.DEEPSLATE_BRICKS)||state.is(Blocks.DEEPSLATE_TILES)||state.is(Blocks.CRACKED_DEEPSLATE_BRICKS))
                return both(Blocks.DEEPSLATE.defaultBlockState(),axis);
        }
        if(material==Material.METAL&&state.getBlock() instanceof WeatheringCopper)
            return both(Blocks.COPPER_BLOCK.defaultBlockState(),axis);
        if(material==Material.METAL&&name.getNamespace().equals("minecraft")&&path.startsWith("waxed_")&&path.contains("copper"))
            return both(Blocks.COPPER_BLOCK.defaultBlockState(),axis);
        return both(state,axis);
    }

    record Grain<T>(T side,T end){}
    private static String unstrip(String path){
        if(path.startsWith("stripped_"))path=path.substring(9);
        if(path.endsWith("_stripped"))path=path.substring(0,path.length()-9);
        return path;
    }
    /** A six-sided bark model supplies good stripped grain but no rings. Look up its log separately. */
    static <T> Grain<T> woodSources(String path,boolean boards,T original,T stripped,Function<String,T> lookup){
        String raw=unstrip(path.substring(path.lastIndexOf('/')+1));
        boolean bark=raw.endsWith("_wood")||raw.endsWith("_hyphae")||raw.endsWith("_bark");
        if(stripped!=null&&!bark)return new Grain<>(stripped,stripped);
        T longitudinal=stripped;
        for(String candidate:woodCandidates(path,boards)){
            T model=lookup.apply(candidate);
            if(model==null)continue;
            if(longitudinal==null)longitudinal=model;
            String type=unstrip(candidate.substring(candidate.lastIndexOf('/')+1));
            if(type.endsWith("_log")||type.endsWith("_stem")||type.endsWith("_block"))
                return new Grain<>(longitudinal,model);
        }
        if(longitudinal==null)longitudinal=original;
        // No end-grain donor: never put bark back on a stripped wood's cross section.
        return new Grain<>(longitudinal,bark||boards?longitudinal:original);
    }
    private static List<String> woodCandidates(String path,boolean boards){
        int i=path.lastIndexOf('/')+1;
        String dir=path.substring(0,i),leaf=path.substring(i);
        String raw=unstrip(leaf);
        String family=raw.replaceFirst("_(log|wood|stem|hyphae|bark|planks|block|mosaic)$","");
        if(family.isEmpty())return List.of();
        var result=new LinkedHashSet<String>();
        if(!boards){
            result.add(dir+"stripped_"+raw);
            result.add(dir+raw+"_stripped");
            if(!dir.isEmpty())result.add("stripped_"+dir+raw);
        }
        if(family.equals("bamboo"))result.add(dir+"stripped_bamboo_block");
        for(String suffix:new String[]{"_log","_stem"}){
            result.add(dir+"stripped_"+family+suffix);
            result.add(dir+family+suffix+"_stripped");
            if(!dir.isEmpty())result.add("stripped_"+dir+family+suffix);
        }
        result.add(dir+family+"_planks");
        result.add(dir+family+"_log");
        result.add(dir+family+"_stem");
        return List.copyOf(result);
    }
}
