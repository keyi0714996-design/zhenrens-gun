package dev.junran.gunworkshop.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.regex.Pattern;
import net.minecraft.world.phys.Vec3;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Declarative spread and an optional, statically recognized sequence of paired muzzle groups. */
record LaserScatter(double stand,double aim,double jitter,double aimedJitter,double vertical,List<Band> bands) {
    record Band(int through,double x,double y){}
    private static final String NUMBER="[+-]?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)";
    private static final Pattern FUNCTION=Pattern.compile("(?ms)^\\s*function\\s+[a-zA-Z_][\\w.]*\\.calcSpread\\(api,\\s*count,\\s*spread\\)\\s*(.*?)^end\\s*$");
    private static final Pattern BRANCH=Pattern.compile("(?m)^\\s*(?:if|elseif) counter <=\\s*(\\d+)\\s+then\\s*\n([^\n]*(?:\n(?!\\s*(?:elseif|else|end)\\b)[^\n]*)*)");
    private static final Pattern ASSIGN=Pattern.compile("(?m)^\\s*(xx|yy)\\s*=\\s*\\1\\s*([+-])\\s*("+NUMBER+")\\s*;?\\s*$");
    private static double value(double v,double max){return Double.isFinite(v)?net.minecraft.util.Mth.clamp(v,0,max):0;}

    static LaserScatter source(JsonObject data,String lua,int rays){
        if(rays<=1)return null;
        var spread=object(data.get("inaccuracy"));
        double stand=value(num(spread,"stand",1),25),aim=value(num(spread,"aim",stand),25);
        var f=FUNCTION.matcher(lua.replaceAll("(?m)--[^\n]*",""));
        if(!f.find())return new LaserScatter(stand,aim,1,1,1,List.of());
        String body=f.group(1);var branches=BRANCH.matcher(body);var bands=new ArrayList<Band>();int previous=0;
        while(branches.find()){
            int end;
            try{end=Integer.parseInt(branches.group(1));}catch(NumberFormatException ignored){break;}
            if(end<=previous || end>rays){bands.clear();break;}
            var writes=ASSIGN.matcher(branches.group(2).strip());double x=0,y=0;int found=0;
            while(writes.find()){
                double n=Double.parseDouble(writes.group(3))*(writes.group(2).equals("-")?-1:1);
                if(!Double.isFinite(n)||Math.abs(n)>2){found=-1;break;}
                if(writes.group(1).equals("xx")){x=n;found|=1;}else{y=n;found|=2;}
            }
            if(found!=3){bands.clear();break;}
            bands.add(new Band(end,x,y));previous=end;
        }
        if(previous!=rays||bands.isEmpty()||!Pattern.compile("return\\s*\\{\\s*xx\\s*,\\s*yy\\s*}").matcher(body).find())
            return new LaserScatter(stand,aim,1,1,1,List.of());
        var spreadScale=Pattern.compile("spread_multiplier\\s*=\\s*("+NUMBER+")").matcher(body);
        double hip=spreadScale.find()?value(Double.parseDouble(spreadScale.group(1)),2):1;
        double ads=spreadScale.find()?value(Double.parseDouble(spreadScale.group(1)),2):hip;
        var vert=Pattern.compile("y_fix_spread\\s*=\\s*("+NUMBER+")").matcher(body);
        return new LaserScatter(stand,aim,hip,ads,vert.find()?value(Double.parseDouble(vert.group(1)),2):1,List.copyOf(bands));
    }

    Vec3 direction(Vec3 sight,int index,long seed,boolean ads){
        var axis=sight.normalize();
        if(axis.lengthSqr()<.5)return sight;
        double degrees=ads?aim:stand, spread=ads?aimedJitter:jitter;
        var random=new SplittableRandom(seed*0x9E3779B97F4A7C15L+index);
        double x=(2*random.nextDouble()-1)*spread,y=(2*random.nextDouble()-1)*spread*vertical;
        for(var band:bands)if(index<band.through){x+=band.x;y+=band.y;break;}
        var right=new Vec3(axis.z,0,-axis.x).normalize();
        if(right.lengthSqr()<.5)right=new Vec3(1,0,0);
        var up=axis.cross(right).normalize();
        return axis.add(right.scale(Math.tan(Math.toRadians(x*degrees))))
                .add(up.scale(Math.tan(Math.toRadians(y*degrees)))).normalize();
    }
    JsonObject save(){
        var groups=new JsonArray();for(var b:bands)groups.add(obj("through",b.through,"x",b.x,"y",b.y));
        return obj("stand",stand,"aim",aim,"jitter",jitter,"aimedJitter",aimedJitter,"vertical",vertical,"bands",groups);
    }
    static LaserScatter load(JsonObject j){
        if((j.size()==0))return null;
        var groups=new ArrayList<Band>();for(var el:array(j,"bands")){var b=object(el); groups.add(new Band((int)num(b,"through",0),num(b,"x",0),num(b,"y",0)));}
        return new LaserScatter(num(j,"stand",1),num(j,"aim",1),num(j,"jitter",1),num(j,"aimedJitter",1),num(j,"vertical",1),List.copyOf(groups));
    }
}
