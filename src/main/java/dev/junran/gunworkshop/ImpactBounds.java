package dev.junran.gunworkshop;

import java.util.BitSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Only damage is saved. The empty part of a door's cell belongs to its current block state. */
public enum ImpactBounds {
    FULL(-1,0), WEST(0,0), EAST(0,13), NORTH(2,0), SOUTH(2,13);
    private final int axis,low;
    private final BitSet air=new BitSet(4096);
    ImpactBounds(int axis,int low){
        this.axis=axis;this.low=low;
        if(axis>=0)for(int i=0;i<4096;i++){
            int depth=((i>>(axis*4))&15)-low;
            if(depth<0||depth>=3)air.set(i);
        }
    }
    public int min(int a){return a==axis?low:0;}
    public int max(int a){return a==axis?low+3:16;}
    public int plane(int a,int sign){return sign<0?min(a):max(a);}
    public boolean outer(ImpactGrid.Face f){return f.plane()==plane(f.axis(),f.sign());}
    int limit(){return this==FULL?ImpactGrid.MAX_REMOVED:3*16*16*3/4;}
    boolean contains(int cell){return !air.get(cell);}
    boolean skin(int x,int y,int z){
        return x==min(0)||x==max(0)-1||y==0||y==15||z==min(2)||z==max(2)-1;
    }
    public BitSet emptyCells(BitSet holes){
        if(this==FULL)return holes;
        var result=(BitSet)air.clone();result.or(holes);return result;
    }
    static ImpactBounds panel(VoxelShape shape){
        if(shape.isEmpty())return null;
        var box=shape.bounds();
        if(box.minY!=0||box.maxY!=1)return null;
        for(var side:values())if(side!=FULL&&box.minX==side.min(0)/16d&&box.maxX==side.max(0)/16d
                &&box.minZ==side.min(2)/16d&&box.maxZ==side.max(2)/16d&&shape.toAabbs().size()==1)return side;
        return null;
    }
    public static ImpactBounds of(BlockState state){
        if(state==null||!(state.getBlock() instanceof DoorBlock))return FULL;
        return panel(state.getCollisionShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO));
    }
    static boolean sameDoor(BlockState a,BlockState b){
        return a.getBlock() instanceof DoorBlock&&a.getBlock()==b.getBlock()
            &&a.getValue(DoorBlock.HALF)==b.getValue(DoorBlock.HALF)
            &&a.getValue(DoorBlock.FACING)==b.getValue(DoorBlock.FACING)
            &&a.getValue(DoorBlock.HINGE)==b.getValue(DoorBlock.HINGE);
    }
    /** Rotate about the hinge, not the block centre. The latch stays at the free end. */
    BitSet turn(BitSet holes,ImpactBounds next){
        if(this==next)return holes;
        if(this==FULL||next==FULL||axis==next.axis)throw new IllegalArgumentException("Not a door swing");
        var moved=new BitSet(4096);
        for(int i=holes.nextSetBit(0);i>=0;i=holes.nextSetBit(i+1)){
            int depth=((i>>(4*axis))&15)-low,along=(i>>(4*(2-axis)))&15;
            if(low==next.low)depth=2-depth;else along=15-along;
            int thin=next.low+depth;
            moved.set(ImpactGrid.index(next.axis==0?thin:along,(i>>4)&15,next.axis==2?thin:along));
        }
        return moved;
    }
}
