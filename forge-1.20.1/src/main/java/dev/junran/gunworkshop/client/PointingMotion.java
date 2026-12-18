package dev.junran.gunworkshop.client;

/** Frame-rate independent screen-space motion. Inputs and outputs are in degrees, time in seconds. */
public final class PointingMotion {
    public record Profile(double turn,double follow,double movement,double idle,double horizontal,double vertical) {
        public Profile {
            if(!(turn>=10&&turn<=400&&follow>=10&&follow<=400&&movement>=0&&movement<=400
                    &&idle>=0&&idle<=400&&horizontal>0&&horizontal<=30&&vertical>0&&vertical<=25))
                throw new IllegalArgumentException("Check turn/follow/movement/idle percentages and angular limits");
        }
    }
    public enum Stance {
        STAND(1,1,1,1), CROUCH(.88,1.07,.7,.6), PRONE(.62,.9,.4,.35);
        final double turn,follow,movement,idle;
        Stance(double t,double f,double m,double i){turn=t;follow=f;movement=m;idle=i;}
    }
    public record Offset(double x,double y) {
        public static final Offset ZERO=new Offset(0,0);
    }
    @FunctionalInterface public interface Layer {
        Offset sample(double time,Stance stance,double travel,double zoom);
    }
    private double lagX,lagY,swayX,swayY,phase,time,impact,previousSide,previousLean,centering;
    private double startX,startY,groundX,groundY;
    private static final double CENTER_SECONDS=.2;
    private boolean grounded;

    public void reset(boolean ground,double side,double lean){
        lagX=lagY=swayX=swayY=phase=time=impact=centering=groundX=groundY=0;
        grounded=ground;previousSide=side;previousLean=lean;
    }
    /** Turn the carried model immediately, with inertia in the screen plane even when lying face up.
     * Keep HOLD's stored cursor separate: centering this transient must not move the dead zone. */
    public Offset groundTurn(Offset base,double weight,double dt,double yaw,double pitch,double follow,double zoom,boolean hold){
        if(weight<=0||dt<=0||dt>.25){groundX=groundY=0;return base;}
        double rate=net.minecraft.util.Mth.clamp(4.1*follow,3,9)*(1+.28*zoom);
        double blend=-Math.expm1(-rate*dt),share=(hold?.70:.84)*blend/(rate*dt);
        groundX=net.minecraft.util.Mth.clamp(groundX*(1-blend)-yaw*share,-24,24);
        groundY=net.minecraft.util.Mth.clamp(groundY*(1-blend)-pitch*share,-17,17);
        // Replace AUTO lag, don't count the same camera turn twice.
        double auto=hold?0:1-.85*zoom;
        return new Offset(net.minecraft.util.Mth.clamp(base.x+weight*(groundX-auto*lagX),-30,30),
                          net.minecraft.util.Mth.clamp(base.y+weight*(groundY-auto*lagY),-25,25));
    }
    /** HOLD only. Consume the part that fits on each axis and return the camera's turn, in degrees.
     * Process each mouse event in order: excess at a limit must never delay a reversal. */
    public Offset splitTurn(double yaw,double pitch,Offset limits,double cameraShare){
        double x=net.minecraft.util.Mth.clamp(lagX,-limits.x,limits.x),y=net.minecraft.util.Mth.clamp(lagY,-limits.y,limits.y);
        double free=1-cameraShare;
        lagX=net.minecraft.util.Mth.clamp(x+yaw*free,-limits.x,limits.x);
        lagY=net.minecraft.util.Mth.clamp(y+pitch*free,-limits.y,limits.y);
        centering=0;
        return new Offset(yaw-(lagX-x),pitch-(lagY-y));
    }
    public Offset step(Profile p,Stance stance,double dt,double yaw,double pitch,double travel,double side,
                       double rise,boolean ground,double lean,double zoom,double follow,double motion,double idle,Layer extra){
        return step(p,stance,dt,yaw,pitch,travel,side,rise,ground,lean,zoom,follow,motion,idle,extra,false,p.horizontal,p.vertical);
    }
    public Offset step(Profile p,Stance stance,double dt,double yaw,double pitch,double travel,double side,
                       double rise,boolean ground,double lean,double zoom,double follow,double motion,double idle,Layer extra,
                       boolean hold,double horizontal,double vertical){
        return step(p,stance,dt,yaw,pitch,travel,side,rise,ground,lean,zoom,follow,motion,idle,extra,
                hold,horizontal,vertical,zoom>0);
    }
    public Offset step(Profile p,Stance stance,double dt,double yaw,double pitch,double travel,double side,
                       double rise,boolean ground,double lean,double zoom,double follow,double motion,double idle,Layer extra,
                       boolean hold,double horizontal,double vertical,boolean aiming){
        if(!hold){
            centering=0;
            double rate=10*p.follow*.01*stance.follow*follow*(1+.65*zoom);
            double blend=-Math.expm1(-rate*dt),mean=blend/(rate*dt);
            lagX=net.minecraft.util.Mth.clamp(lagX*(1-blend)-yaw*mean,-p.horizontal,p.horizontal);
            lagY=net.minecraft.util.Mth.clamp(lagY*(1-blend)-pitch*mean,-p.vertical,p.vertical);
        }else if(aiming){
            // ADS intent ends immediately, even while the zoom-out animation is still playing.
            if(centering==0){startX=lagX;startY=lagY;}
            centering=Math.min(1,centering+dt/CENTER_SECONDS);
            double t=1-centering;
            double remaining=t*t*(3-2*t);
            lagX=startX*remaining;lagY=startY*remaining;
        }else{
            // HOLD integrates mouse events, never camera deltas (including recoil and teleports).
            centering=0;
            lagX=net.minecraft.util.Mth.clamp(lagX,-horizontal,horizontal);
            lagY=net.minecraft.util.Mth.clamp(lagY,-vertical,vertical);
        }
        if(!grounded&&ground)impact=1;
        grounded=ground;
        impact*=Math.exp(-dt*9);
        phase+=dt*(5+3.5*travel);
        time+=dt;
        double k=-Math.expm1(-dt*13);
        swayX+=(previousSide-side)*.8+(previousLean-lean)*1.3;
        previousSide=side;previousLean=lean;
        swayX+=(travel*.95*Math.sin(phase)-.6*side-swayX)*k;
        swayY+=(travel*.55*Math.sin(2*phase)+1.2*rise+2.4*impact-swayY)*k;
        double m=p.movement*.01*stance.movement*motion,i=p.idle*.01*stance.idle*idle;
        var layer=extra==null?Offset.ZERO:extra.sample(time,stance,travel,zoom);
        double x=lagX+m*swayX+i*.095*Math.sin(time*2.3)+layer.x;
        double y=lagY+m*swayY+i*.075*Math.sin(time*3.7)+layer.y;
        if(hold){
            // Movement and breathing are transient layers, never integrated into the retained angle.
            x=lagX+(x-lagX)*(1-zoom);y=lagY+(y-lagY)*(1-zoom);
            return new Offset(net.minecraft.util.Mth.clamp(x,-horizontal,horizontal),net.minecraft.util.Mth.clamp(y,-vertical,vertical));
        }
        double scale=1-.85*zoom;
        return new Offset(scale*net.minecraft.util.Mth.clamp(x,-p.horizontal,p.horizontal),scale*net.minecraft.util.Mth.clamp(y,-p.vertical,p.vertical));
    }
}
