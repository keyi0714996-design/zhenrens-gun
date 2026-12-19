package dev.junran.gunworkshop;

import java.util.HashMap;
import java.util.Map;

/** Server and client share the same defaults. P is a budget, D a radius percentage, R a distance in blocks. */
public record ImpactProfile(int penetration,int destruction,int range) {
    public enum Field {
        PENETRATION("penetration",1,1600), DESTRUCTION("destruction",25,250), RANGE("range",1,2048);
        public final String id,prefix;
        public final int min,max;
        Field(String id,int min,int max){this.id=id;this.min=min;this.max=max;prefix="@"+id+":";}
        public boolean valid(int n){return n>=min&&n<=max;}
        public int clamp(double n){return (int)Math.round(Math.min(max,Math.max(min,Double.isFinite(n)?n:min)));}
        public int get(ImpactProfile p){return switch(this){case PENETRATION->p.penetration;case DESTRUCTION->p.destruction;case RANGE->p.range;};}
    }
    // Workshop tuning, not physical units. Ten penetration points pay for one neutral voxel.
    // Use stable item IDs: translated names and pack guns with identical paths are unrelated.
    private static final Map<String,ImpactProfile> STOCK=new HashMap<>();
    private static void stock(String id,int p,int d,int r){
        String key=id.contains(":")?id:"superbwarfare:"+id;
        if(STOCK.putIfAbsent(key,new ImpactProfile(p,d,r))!=null)throw new IllegalStateException(key);
    }
    static {
        // Sidearms and compact guns. Identical Glock ammunition shares a baseline.
        stock("glock_17",46,100,20); stock("glock_18",46,100,20); stock("mp_443",49,100,22);
        stock("m_1911",44,105,20); stock("trachelium",84,100,48);
        stock("mp_5",54,100,28); stock("vector",51,100,25); stock("nail_gun",35,70,16);
        // Each pellet pays separately. A volley does not pool its penetration.
        stock("aa_12",29,90,15); stock("m_870",32,90,18);
        stock("m_1897",36,95,17); stock("homemade_shotgun",26,95,12);
        // Rifles, carbines and support weapons.
        stock("a_762",88,100,55); stock("ak_12",82,100,54); stock("ak_47",86,100,50);
        stock("hk_416",81,100,52); stock("m_4",79,100,50); stock("qbz_191",85,100,58);
        stock("qbz_95",84,100,55); stock("insidious",77,100,42); stock("reforging",89,100,58);
        stock("marlin",71,105,40); stock("sks",96,100,65); stock("mk_14",123,100,78);
        stock("svd",137,100,90); stock("ql_1031",113,85,85);
        stock("m_60",112,100,65); stock("rpk",91,100,58); stock("devotion",95,100,62);
        stock("minigun",89,100,55); stock("m_2_hb",270,125,150);
        // Precision and heavy guns. High target damage alone does not imply high penetration.
        stock("hanyang_88",141,100,88); stock("hanyang_88_re",172,105,110);
        stock("k_98",149,100,100); stock("mosin_nagant",151,100,105);
        stock("awm",181,105,120); stock("m_98b",190,105,125); stock("sentinel",205,100,130);
        stock("hunting_rifle",218,130,110); stock("ntw_20",398,150,160);
        // Special projectiles: local mark only, no promotion to kinetic continuation.
        stock("bocek",34,65,50); stock("taser",8,50,8); stock("beast_gun_test",52,110,24);
        stock("gp_25",32,125,32); stock("sub_weapon_gp_25",32,125,32);
        stock("m_79",36,125,36); stock("secondary_cataclysm",42,130,40);
        stock("igla_9k38",42,120,90); stock("javelin",65,145,100); stock("rpg",55,145,70);
        stock("raubtier",120,155,100); stock("super_star_shooter",50,140,42);
        stock("junran_hd2:mgx42",92,100,54); stock("junran_hd2:s11",47,85,42);
        stock("junran_hd2:cremator",8,65,10);
    }
    public static ImpactProfile preset(String gun,String ammo){
        var base=STOCK.get(gun);
        if(base==null||ammo.isEmpty())return base;
        // AmmoConsumer can retain SBW's symbolic ammo group rather than an item ID.
        boolean pellets=ammo.contains(":@ShotgunAmmo:")||ammo.contains(":ShotgunAmmo:")||ammo.contains(":shotgun_ammo:");
        if(gun.equals("superbwarfare:trachelium")&&pellets)return new ImpactProfile(38,95,18);
        if(gun.equals("superbwarfare:secondary_cataclysm")&&pellets)return new ImpactProfile(48,100,23);
        if(ammo.contains(":superbwarfare:smoke_gun_grenade:"))return new ImpactProfile(18,70,24);
        if(gun.equals("superbwarfare:rpg")&&ammo.contains(":superbwarfare:rpg_rocket_standard:"))return new ImpactProfile(75,120,84);
        if(gun.equals("junran_hd2:s11")){
            if(ammo.contains(":s11_plain_ammo:"))return new ImpactProfile(58,80,52);
            if(ammo.contains(":s11_tether_ammo:"))return new ImpactProfile(22,70,26);
            if(ammo.contains(":s11_smoke_ammo:"))return new ImpactProfile(20,75,28);
            if(ammo.contains(":s11_impact_ammo:"))return new ImpactProfile(35,115,35);
            if(ammo.contains(":s11_delayed_ammo:"))return new ImpactProfile(39,110,38);
        }
        return base;
    }
    public static ImpactProfile automatic(double damage,double speed){
        return new ImpactProfile(Field.PENETRATION.clamp(9*damage),100,Field.RANGE.clamp(Math.max(8,3*speed)));
    }
    public double radius(){return 1.4*destruction/100.;}
    // Air travel and cover spend the same distance allowance. Past R the projectile can still
    // leave a mark. SBW is solely responsible for native target damage falloff and lifetime.
    double power(double distance,double reserve){
        double excess=Math.max(0,distance/range-1);
        return penetration*.1*reserve/(1+excess*excess);
    }
    static double resistance(double hardness){return .85+.12*Math.max(0,Math.min(15,hardness));}
    static double graze(ImpactGrid.Material m,double power,double resistance){
        // Reference: P=80 on stone, P=120 on iron. Harder faces deflect at steeper angles.
        double ratio=8*resistance/Math.max(.1,power);
        // Weak rounds cannot turn a near-normal impact into a ricochet.
        return Math.min(.50,m.graze*(.45+.70*ratio/(1+ratio)));
    }
    // Count exits, not hits. The first target always receives normal SBW damage.
    private static final double BODY_COST=40;
    public int bodyExits(){return (int)(penetration/BODY_COST);}
    private static final double ARMOR_COST=3;
    public int armorLimit(){return (int)Math.floor((penetration-BODY_COST)/ARMOR_COST);}
    double afterBody(double distance,double reserve,int armor){
        double available=10*power(distance,reserve);
        double cost=BODY_COST+ARMOR_COST*Math.max(0,armor);
        if(!(available+1e-8>=cost))return -1;
        return Math.max(0,reserve*(1-cost/available));
    }
    double rangeCost(double spentFraction){return range*Math.max(0,Math.min(1,spentFraction))*.65;}
}
