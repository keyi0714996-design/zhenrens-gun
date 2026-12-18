package dev.junran.gunworkshop;

import net.minecraftforge.common.ForgeConfigSpec;

public final class WorkshopOptions {
    public enum ReticleMode { FIXED, DYNAMIC, BOTH, HIDDEN }
    public enum ReturnMode { AUTO, HOLD }
    public enum StaminaHud { SBW, PARCOOL }
    public static final ForgeConfigSpec.EnumValue<StaminaHud> STAMINA_HUD;
    public static final ForgeConfigSpec.EnumValue<ReturnMode> RETURN_MODE;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> POINTING_TUNING;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> GRIPS;
    public static final ForgeConfigSpec.EnumValue<ReticleMode> RETICLE_MODE;
    public static final ForgeConfigSpec.BooleanValue HIT_MARKERS;
    public static final ForgeConfigSpec.BooleanValue POINTING;
    public static final ForgeConfigSpec.IntValue CROSS_RGB, RING_RGB, TURN, FOLLOW, CAMERA_SHARE, MOTION, IDLE;
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec WORLD;
    public static final ForgeConfigSpec.BooleanValue MANUAL_THROW, SHOW_THROW_PATH, ALLOW_THROW_PATH;
    public static final ForgeConfigSpec.IntValue THROW_PATH_BLOCKS, THROW_PREVIEW_LENGTH;
    public static final ForgeConfigSpec.BooleanValue PACK_SIDEBAR;
    public static final ForgeConfigSpec.BooleanValue PACK_GRADES;
    public static final ForgeConfigSpec.BooleanValue PHOTON_CREMATOR;
    public static final ForgeConfigSpec.BooleanValue VISUAL_MAG;
    public static final ForgeConfigSpec.IntValue VISUAL_MAG_SECONDS;
    public static final ForgeConfigSpec.BooleanValue PARCOOL, RUN_STOW, SHOT_STAMINA, TURN_CAMERA, PARKOUR_CAMERA;
    public static final ForgeConfigSpec.DoubleValue BREATH_DRAIN,FIRE_MULTIPLIER,THROW_COST;
    public static final ForgeConfigSpec.DoubleValue RUN_CAMERA, RUN_SWAY, BLOCK_COST, FIRE_PRONE, FIRE_CROUCH, FIRE_MOVE, FIRE_RUN, FIRE_AIM, FIRE_REST, FIRE_FATIGUE, FIRE_LIMIT;
    public static final ForgeConfigSpec.ConfigValue<java.util.List<? extends String>> FIRE_RATES,FIRE_IMPULSES;
    public static final ForgeConfigSpec.IntValue AIM_RECOVERY;
    public static final ForgeConfigSpec.DoubleValue SLIDE_SWAY,DIVE_SWAY;
    public static final ForgeConfigSpec.BooleanValue PARKOUR_HANDS;
    public enum HandRule { STOW, ONE, BOTH }
    public static final ForgeConfigSpec.BooleanValue TWO_STAGE_RUN, RUN_SLIDE, KEEP_CARRY, ROLL_CARRY;
    public static final ForgeConfigSpec.IntValue RUN_WINDOW, RUN_BONUS, SWIM_BONUS;
    public static final ForgeConfigSpec.EnumValue<HandRule> CLIMB_HANDS, VAULT_HANDS, OVERHEAD_HANDS, SLIDE_HANDS, ROLL_HANDS;
    public static final ForgeConfigSpec.IntValue HAND_TICKS,BREATH_RECOVERY;
    public static final ForgeConfigSpec.DoubleValue SHIELD_WEIGHT,BACK_WEIGHT,ARMOR_WEIGHT,ACCESSORY_WEIGHT;
    public static final ForgeConfigSpec.DoubleValue LOAD_COST,FATIGUE_SWAY;
    public static final ForgeConfigSpec.DoubleValue DIVE_COST,PEEK_COST,CRAWL_COST,BASH_COST,MELEE_COST;
    static {
        var builder=new ForgeConfigSpec.Builder();
        PHOTON_CREMATOR=builder.comment("Photon 2 integration: render the adapted HD2 fire sheets. Off uses the workshop HDR plume.")
                .define("photonCremator",true);
        PACK_SIDEBAR=builder.translation("junran_gun_workshop.config.packSidebar")
                .comment("Show content pack filters on Superb Warfare creative tabs.")
                .define("packSidebar",true);
        PACK_GRADES=builder.define("packGrades",true);
        VISUAL_MAG=builder.define("visualDroppedMagazines",true);
        VISUAL_MAG_SECONDS=builder.defineInRange("visualMagazineSeconds",15,1,120);
        GRIPS=builder.comment("Visual only. item id=base style,stocked style. AUTO inherits, NATIVE uses the original renderer.")
                .<String>defineListAllowEmpty("thirdPersonGrips",java.util.List.of(),GripTuning::valid);
        builder.push("pointing");
        POINTING=builder.define("enabled",true);
        RETICLE_MODE=builder.defineEnum("display",ReticleMode.BOTH);
        HIT_MARKERS=builder.define("hitMarkers",true);
        RETURN_MODE=builder.comment("AUTO follows the camera; HOLD retains the hip offset until aiming.")
                .defineEnum("returnMode",ReturnMode.AUTO);
        CAMERA_SHARE=builder.comment("HOLD: camera share of in-zone hip movement with directional fire enabled.")
                .defineInRange("cameraSharePercent",65,5,95);
        POINTING_TUNING=builder.comment("Item id or #family=turn percent,horizontal degrees,vertical degrees. 100,0,0 inherits.")
                .<String>defineListAllowEmpty("tuning",java.util.List.of(),PointingTuning::valid);
        CROSS_RGB=builder.comment("Camera cross RGB, 0x000000 to 0xFFFFFF in decimal.").defineInRange("crossRgb",0xffffff,0,0xffffff);
        RING_RGB=builder.comment("Direction ring RGB, independent of the cross.").defineInRange("ringRgb",0xffffff,0,0xffffff);
        TURN=builder.defineInRange("turnPercent",100,15,200);
        FOLLOW=builder.defineInRange("followPercent",100,15,200);
        MOTION=builder.defineInRange("motionPercent",100,0,200);
        IDLE=builder.defineInRange("idlePercent",100,0,200);
        builder.pop();
        builder.comment("ParCool 4 optional integration. Costs are fixed points (20 native ParCool units per point); zero makes an action free.")
                .push("sharedStamina");
        PARCOOL=builder.define("enabled",true);
        STAMINA_HUD=builder.comment("Choose one native stamina display. Does not change stamina sharing or costs.")
                .defineEnum("display",StaminaHud.SBW);
        PARKOUR_HANDS=builder.comment("Yield hands and body to active ParCool actions.").define("actionBridge",true);
        TWO_STAGE_RUN=builder.comment("Double tap when Sprint and ParCool Fast Move share a hold key.")
                .define("twoStageSprint",true);
        RUN_WINDOW=builder.defineInRange("sprintTapTicks",6,3,12);
        RUN_BONUS=builder.defineInRange("localFastRunBonusPercent",100,25,200);
        SWIM_BONUS=builder.defineInRange("localFastSwimBonusPercent",100,25,200);
        RUN_SLIDE=builder.define("sneakSlide",true);
        RUN_STOW=builder.define("fastRunStow",true);
        RUN_CAMERA=builder.defineInRange("fastRunCamera",1.,0.,2.);
        RUN_SWAY=builder.defineInRange("fastRunSway",1.,0.,2.);
        SLIDE_SWAY=builder.defineInRange("slideSway",1.,0.,2.);
        DIVE_SWAY=builder.defineInRange("diveSway",1.,0.,2.);
        AIM_RECOVERY=builder.defineInRange("aimRecoveryPercent",65,0,100);
        SHOT_STAMINA=builder.define("shotStamina",true);
        FIRE_MULTIPLIER=builder.defineInRange("firingCostMultiplier",2.,0.,8.);
        THROW_COST=builder.defineInRange("throwCost",4.,0.,100.);
        FIRE_RATES=builder.comment("Firing: item id or #family=fixed points per second. Absent inherits; zero is free.")
                .<String>defineListAllowEmpty("fireRates",java.util.List.of(),FireRates::valid);
        FIRE_IMPULSES=builder.comment("Additional fixed points per confirmed impulse. Zero disables the extra cost.")
                .<String>defineListAllowEmpty("fireImpulses",java.util.List.of(),FireRates::valid);
        FIRE_PRONE=builder.defineInRange("fireProne",.5,0.,4.);
        FIRE_CROUCH=builder.defineInRange("fireCrouch",.75,0.,4.);
        FIRE_MOVE=builder.defineInRange("fireMoving",1.35,0.,4.);
        FIRE_RUN=builder.defineInRange("fireFastRun",1.85,0.,4.);
        FIRE_AIM=builder.defineInRange("fireAiming",1.25,0.,4.);
        FIRE_REST=builder.defineInRange("fireDeployed",.4,0.,4.);
        FIRE_LIMIT=builder.defineInRange("fireLimitPerSecond",12.,0.,100.);
        FIRE_FATIGUE=builder.defineInRange("fireSustainedExtra",.5,0.,4.);
        BLOCK_COST=builder.comment("Fixed points per damage blocked. Legacy key retained for existing configurations.").defineInRange("shieldBlockPercentPerPoint",.65,0.,100.);
        KEEP_CARRY=builder.comment("Keep a one-handed item visible during assisted climbs. Use is still suspended.")
                .define("keepClimbItem",true);
        CLIMB_HANDS=builder.comment("STOW = automatically free the required hands, ONE = need a free hand, BOTH = need both free.")
                .defineEnum("climbHands",HandRule.ONE);
        VAULT_HANDS=builder.defineEnum("vaultHands",HandRule.ONE);
        OVERHEAD_HANDS=builder.defineEnum("overheadHands",HandRule.BOTH);
        SLIDE_HANDS=builder.defineEnum("slideHands",HandRule.STOW);
        ROLL_HANDS=builder.defineEnum("rollHands",HandRule.STOW);
        ROLL_CARRY=builder.comment("Fold a single supported gun against the torso during a roll. Two filled slots still stow.")
                .define("rollCarry",true);
        HAND_TICKS=builder.defineInRange("transitionTicks",3,0,10);
        SHIELD_WEIGHT=builder.defineInRange("shieldWeight",4.,0,50);
        BACK_WEIGHT=builder.defineInRange("backWeight",2.,0,50);
        ARMOR_WEIGHT=builder.defineInRange("armorWeight",1.,0,50);
        ACCESSORY_WEIGHT=builder.defineInRange("accessoryWeight",.25,0,50);
        LOAD_COST=builder.comment("Extra stamina cost per equipped weight point (percent). Zero disables load cost.")
                .defineInRange("loadCostPercent",2.,0,20);
        FATIGUE_SWAY=builder.comment("Extra idle sway when exhausted, as a multiple of normal sway.")
                .defineInRange("fatigueSway",2.,0,8);
        BREATH_DRAIN=builder.comment("Workshop points per second of active breath hold. Zero restores the recovery-only rule.")
                .defineInRange("breathPointsPerSecond",20.,0,100);
        BREATH_RECOVERY=builder.comment("Natural recovery during a free breath hold (percent).")
                .defineInRange("breathRecoveryPercent",50,1,100);
        DIVE_COST=builder.defineInRange("dive",12.,0,100);
        PEEK_COST=builder.defineInRange("peekPerTick",.045,0,100);
        CRAWL_COST=builder.defineInRange("crawlPerTick",.08,0,100);
        BASH_COST=builder.defineInRange("shieldBash",7.,0,100);
        MELEE_COST=builder.defineInRange("melee",6.,0,100);
        builder.pop();
        builder.push("motion");
        // Opt in separately: previous releases wrote a true default to sharedStamina.turnCamera.
        TURN_CAMERA=builder.comment("Bank the first-person view during prone turns.").define("followTurns",false);
        PARKOUR_CAMERA=builder.comment("Follow ParCool rolls and flips in first person.").define("followParkour",false);
        MANUAL_THROW=builder.comment("Start each throw at level 2 instead of following the charge ceiling. Scrolling works in both modes.").define("manualThrow",false);
        SHOW_THROW_PATH=builder.comment("Show the world guide if permitted by the server.").define("showThrowPath",true);
        THROW_PREVIEW_LENGTH=builder.comment("Preferred guide length in blocks, capped by the server including any rebound.")
                .defineInRange("throwPreviewLength",8,1,64);
        builder.pop();
        SPEC=builder.build();
        var world=new ForgeConfigSpec.Builder();
        world.push("throwGuide");
        ALLOW_THROW_PATH=world.comment("Allow the in-world throw guide for all players.").define("enabled",true);
        THROW_PATH_BLOCKS=world.comment("Maximum length of the entire guide in blocks, including a bounce. Zero disables it.")
                .defineInRange("maxBlocks",16,0,64);
        world.pop();
        WORLD=world.build();
    }
    private WorkshopOptions(){}
}
