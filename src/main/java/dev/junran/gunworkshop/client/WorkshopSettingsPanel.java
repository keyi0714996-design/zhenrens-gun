package dev.junran.gunworkshop.client;

import dev.isxander.yacl3.api.*;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.gui.YACLScreen;
import dev.junran.gunworkshop.BlockHoles;
import dev.junran.gunworkshop.MuzzleOrigin;
import dev.junran.gunworkshop.WorkshopAbilities;
import dev.junran.gunworkshop.WorkshopOptions;
import dev.junran.gunworkshop.WorkshopRecoilOption;
import dev.junran.gunworkshop.bridge.BridgeFiles;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.function.*;

/** Loaded only by clients with YACL. Values are live; closing never replays a stale server value. */
final class WorkshopSettingsPanel {
    private static final String KEY="junran_gun_workshop.panel.";
    private static final ResourceLocation HOLE_IMAGE=ResourceLocation.parse("junran_gun_workshop:textures/gui/settings/block_holes.png");
    private static Component text(String key){return Component.translatable(KEY+key);}
    private static boolean inWorld(){return Minecraft.getInstance().player!=null && Minecraft.getInstance().getConnection()!=null;}
    private static boolean mayChangeRecoil(){return inWorld() && Minecraft.getInstance().player.getPersistentData().getBoolean("JunranCanSetRecoil");}
    private static boolean mayChangeOrigin(){return inWorld()&&MuzzleOrigin.editable(Minecraft.getInstance().level);}
    private static Live origin(boolean zoom){
        return new Live(!zoom,()->MuzzleOrigin.enabled(Minecraft.getInstance().level,zoom),
                v->PacketDistributor.sendToServer(new MuzzleOrigin.Request(zoom,v)),WorkshopSettingsPanel::mayChangeOrigin);
    }
    private static String holeStatus(boolean on){
        int f=LinkProvider.holeFlags();
        if(!inWorld())return "enter";
        if((f&8)==0)return "waiting";
        if((f&3)==0)return "absent";
        if((f&3)!=2)return "unsupported";
        return on?"on":"off";
    }

    // Unlike YACL's staged binding, the authoritative value may also change on the server.
    // Sync reads it back without sending a second edit or offering to undo another player's change.
    private static final class Live implements StateManager<Boolean> {
        private final BooleanSupplier read,enabled;
        private final Consumer<Boolean> write;
        private final boolean initial;
        private boolean value;
        private StateListener<Boolean> listener=StateListener.noop();
        Live(boolean initial,BooleanSupplier read,Consumer<Boolean> write,BooleanSupplier enabled){
            this.initial=initial;this.read=read;this.write=write;this.enabled=enabled;value=read.getAsBoolean();
        }
        public Boolean get(){return value;}
        public void set(Boolean next){if(enabled.getAsBoolean() && next!=get().booleanValue()){write.accept(next);sync();}}
        private void update(boolean next){if(value!=next){boolean old=value;value=next;listener.onStateChange(old,next);}}
        public void sync(){update(read.getAsBoolean());}
        public void apply(){}
        public boolean isSynced(){return true;}
        public boolean isAlwaysSynced(){return true;}
        public boolean isDefault(){return value==initial;}
        public void resetToDefault(ResetAction action){set(initial);}
        public void addListener(StateListener<Boolean> next){listener=listener.andThen(next);}
    }
    private static Option<Boolean> option(String id,Live state,BooleanSupplier enabled,Function<Boolean,Component> display,OptionDescription description){
        return Option.<Boolean>createBuilder().name(text("option."+id)).description(description)
                .stateManager(state).available(enabled.getAsBoolean())
                .controller(o->BooleanControllerBuilder.create(o).formatValue(display::apply)).build();
    }
    private static OptionGroup group(String name,Option<?>... items){
        return OptionGroup.createBuilder().name(text("group."+name)).options(java.util.List.of(items)).collapsed(false).build();
    }
    private static Option<Boolean> motionOption(String name,String description,net.neoforged.neoforge.common.ModConfigSpec.BooleanValue value){
        return Option.<Boolean>createBuilder().name(Component.literal(name))
                .description(OptionDescription.of(Component.literal(description)))
                .stateManager(new Live(value.getDefault(),value::get,v->{value.set(v);value.save();},()->true))
                .controller(BooleanControllerBuilder::create).build();
    }
    private static Option<java.awt.Color> reticleColor(String name,net.neoforged.neoforge.common.ModConfigSpec.IntValue rgb){
        return Option.<java.awt.Color>createBuilder().name(text("option."+name)).description(OptionDescription.of(text("desc."+name)))
                .binding(java.awt.Color.WHITE,()->new java.awt.Color(rgb.get()),c->{rgb.set(c.getRGB()&0xffffff);rgb.save();})
                .controller(o->dev.isxander.yacl3.api.controller.ColorControllerBuilder.create(o).allowAlpha(false)).build();
    }
    private static Option<Integer> percent(String name,net.neoforged.neoforge.common.ModConfigSpec.IntValue value,int min){
        return percent(name,value,min,200);
    }
    private static Option<Integer> percent(String name,net.neoforged.neoforge.common.ModConfigSpec.IntValue value,int min,int max){
        return Option.<Integer>createBuilder().name(text("option."+name)).description(OptionDescription.of(text("desc."+name)))
                .binding(value.getDefault(),value::get,v->{value.set(v);value.save();})
                .controller(o->dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder.create(o).range(min,max).step(5)
                        .formatValue(v->Component.literal(v+"%"))).build();
    }
    private static Live worldRule(MuzzleOrigin.Rule rule){
        return new Live(rule.initial,()->rule.enabled(Minecraft.getInstance().level),
                v->PacketDistributor.sendToServer(rule.set(v)),WorkshopSettingsPanel::mayChangeOrigin);
    }
    private static ConfigCategory pointing(Option<Boolean> directional,Option<Boolean> hipSpread){
        var enabled=WorkshopOptions.POINTING;
        var mode=WorkshopOptions.RETICLE_MODE;
        var behavior=WorkshopOptions.RETURN_MODE;
        var response=Option.<WorkshopOptions.ReturnMode>createBuilder().name(text("option.response"))
                .description(OptionDescription.of(text("desc.response")))
                .binding(WorkshopOptions.ReturnMode.AUTO,behavior::get,v->{
                    behavior.set(v);behavior.save();
                    if(inWorld())MuzzleOrigin.syncPreference(Minecraft.getInstance().level);
                })
                .controller(o->dev.isxander.yacl3.api.controller.EnumControllerBuilder.create(o).enumClass(WorkshopOptions.ReturnMode.class)
                        .formatValue(v->{
                            var level=Minecraft.getInstance().level;
                            if(v==WorkshopOptions.ReturnMode.HOLD&&level!=null&&!MuzzleOrigin.inherits(level)
                                    &&!MuzzleOrigin.Rule.POINTING.enabled(level))return text("response.paused");
                            return text("response."+v.name());
                        })).build();
        var tuning=ButtonOption.createBuilder().name(text("option.tuning")).text(text("tuning.open"))
                .description(OptionDescription.of(text("desc.tuning")))
                .action((YACLScreen parent)->Minecraft.getInstance().setScreen(PointingSettings.open(parent))).build();
        var on=Option.<Boolean>createBuilder().name(text("option.pointing")).description(OptionDescription.of(text("desc.pointing")))
                .binding(true,enabled::get,v->{enabled.set(v);enabled.save();}).controller(BooleanControllerBuilder::create).build();
        var display=Option.<WorkshopOptions.ReticleMode>createBuilder().name(text("option.reticles")).description(OptionDescription.of(text("desc.reticles")))
                .binding(WorkshopOptions.ReticleMode.BOTH,mode::get,v->{mode.set(v);mode.save();})
                .controller(o->dev.isxander.yacl3.api.controller.EnumControllerBuilder.create(o).enumClass(WorkshopOptions.ReticleMode.class)
                        .formatValue(v->text("reticle."+v.name()))).build();
        var markers=WorkshopOptions.HIT_MARKERS;
        var hitMarkers=Option.<Boolean>createBuilder().name(text("option.hitMarkers")).description(OptionDescription.of(text("desc.hitMarkers")))
                .binding(true,markers::get,v->{markers.set(v);markers.save();}).controller(BooleanControllerBuilder::create).build();
        return ConfigCategory.createBuilder().name(text("page.pointing")).tooltip(text("hint.pointing"))
                .group(group("reticles",on,display,reticleColor("cross",WorkshopOptions.CROSS_RGB),reticleColor("ring",WorkshopOptions.RING_RGB),hitMarkers))
                .group(group("response",response,percent("cameraShare",WorkshopOptions.CAMERA_SHARE,5,95),tuning))
                .group(group("pointing",percent("turn",WorkshopOptions.TURN,15),percent("follow",WorkshopOptions.FOLLOW,15),
                        percent("movement",WorkshopOptions.MOTION,0),percent("idle",WorkshopOptions.IDLE,0)))
                .group(group("firing",directional,hipSpread)).build();
    }
    private static ButtonOption packFolder(){
        var path=BridgeFiles.inputDirectory();
        String status="本次启动：发现 "+BridgeFiles.choices.size()+" 个枪包，已注册 "+BridgeFiles.registeredCount()+" 件物品。";
        if(BridgeFiles.scanErrors()>0)status+="\n读取失败 "+BridgeFiles.scanErrors()+" 项，详见 .sbw-tacz-cache/discovery.json。";
        return ButtonOption.createBuilder().name(Component.literal("枪包同步目录 · sbw tacz")).text(Component.literal("打开文件夹"))
                .description(OptionDescription.of(Component.literal(status+"\n\n将原包放入此目录，重启游戏后自动识别。支持 ZIP、JAR、TACZ 或已解压的枪包目录。\n\n"+path)))
                .action((YACLScreen screen)->{
                    try{
                        java.nio.file.Files.createDirectories(path);
                        net.minecraft.Util.getPlatform().openFile(path.toFile());
                    }catch(java.io.IOException|SecurityException e){
                        SystemToast.add(Minecraft.getInstance().getToasts(),SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                                Component.literal("无法打开枪包目录"),Component.literal("请检查目录和访问权限："+path));
                    }
                }).build();
    }
    // Root rows have no disclosure arrow. An absent provider never gets a binding or a child page.
    private static ButtonOption unavailable(Component name,LinkProvider provider){
        return ButtonOption.createBuilder().name(name).text(provider.unavailableReason()).available(false)
                .action((YACLScreen ignored)->{}).build();
    }
    private static ConfigCategory links(Option<Boolean> bore){
        var page=ConfigCategory.createBuilder().name(text("page.links")).tooltip(text("hint.links"));
        var parkour=Component.translatable("junran.link.parkour");
        if(LinkProvider.PARCOOL.available()){
            page.option(ButtonOption.createBuilder().name(parkour).text(Component.translatable("junran.link.open"))
                    .description(OptionDescription.of(Component.translatable("junran.link.parkourHint",LinkProvider.PARCOOL.version())))
                    .action(ParkourSettings::open).build());
        }else page.option(unavailable(parkour,LinkProvider.PARCOOL));
        page.option(bore!=null?bore:unavailable(text("option.holes"),LinkProvider.HOLES));
        if(LinkProvider.PHOTON.available()){
            var photon=new Live(true,WorkshopOptions.PHOTON_CREMATOR::get,
                    v->{WorkshopOptions.PHOTON_CREMATOR.set(v);WorkshopOptions.PHOTON_CREMATOR.save();},LinkProvider.PHOTON::available);
            page.option(option("photon",photon,LinkProvider.PHOTON::available,
                    v->Component.translatable(v?"options.on":"options.off"),OptionDescription.of(text("desc.photon"))));
        }else page.option(unavailable(text("option.photon"),LinkProvider.PHOTON));
        page.option(ButtonOption.createBuilder().name(Component.translatable("junran.link.title"))
                .text(Component.translatable("junran.link.open")).description(OptionDescription.of(Component.translatable("junran.link.options")))
                .action((YACLScreen parent)->Minecraft.getInstance().setScreen(new LinkOptions(parent))).build());
        return page.build();
    }
    static Screen open(Screen parent){
        if(inWorld()){
            if(LinkProvider.HOLES.available())PacketDistributor.sendToServer(new BlockHoles.Request(-1));
            PacketDistributor.sendToServer(new WorkshopRecoilOption.Request(-1));
            PacketDistributor.sendToServer(new MuzzleOrigin.Request(0));
        }
        var physical=new Live(false,()->inWorld() && WorkshopAbilities.physical(Minecraft.getInstance().player),
                v->PacketDistributor.sendToServer(new WorkshopAbilities.Supply(v)),WorkshopSettingsPanel::inWorld);
        var magazines=new Live(false,()->inWorld()&&dev.junran.gunworkshop.BoxMagazine.enabled(Minecraft.getInstance().player),v->PacketDistributor.sendToServer(new dev.junran.gunworkshop.BoxMagazine.Setting(v)),WorkshopSettingsPanel::inWorld);
        var holes=LinkProvider.HOLES.available()?new Live(false,()->(LinkProvider.holeFlags()&4)!=0,
                v->PacketDistributor.sendToServer(new BlockHoles.Request(v?1:0)),LinkProvider::canEditImpact):null;
        var sidebar=new Live(true,WorkshopOptions.PACK_SIDEBAR::get,v->{WorkshopOptions.PACK_SIDEBAR.set(v);WorkshopOptions.PACK_SIDEBAR.save();},()->true);
        var recoil=new Live(false,()->inWorld()&&WorkshopRecoilOption.enabled(Minecraft.getInstance().level),
                v->PacketDistributor.sendToServer(new WorkshopRecoilOption.Request(v?1:0)),WorkshopSettingsPanel::mayChangeRecoil);
        var grades=new Live(false,WorkshopOptions.PACK_GRADES::get,v->{WorkshopOptions.PACK_GRADES.set(v);WorkshopOptions.PACK_GRADES.save();},WorkshopOptions.PACK_SIDEBAR::get);
        var ammo=option("ammo",physical,WorkshopSettingsPanel::inWorld,v->text(!inWorld()?"state.enter":v?"supply.inventory":"supply.native"),
                OptionDescription.of(text("desc.ammo")));
        var bore=holes==null?null:option("holes",holes,LinkProvider::canEditImpact,v->text("state."+holeStatus(v)),
                OptionDescription.createBuilder().text(text("desc.holes"),text("desc.provider"),text("desc.access")).image(HOLE_IMAGE,448,252).build());
        Function<Boolean,Component> toggle=v->Component.translatable(v?"options.on":"options.off");
        BooleanSupplier boxOn=()->inWorld()&&dev.junran.gunworkshop.BoxMagazine.enabled(Minecraft.getInstance().player);
        var fastState=new Live(true,()->inWorld()&&dev.junran.gunworkshop.BoxMagazine.fast(Minecraft.getInstance().player),v->PacketDistributor.sendToServer(new dev.junran.gunworkshop.BoxMagazine.Packing(v)),boxOn);
        var packMode=option("fastpack",fastState,boxOn,v->text(v?"pack.fast":"pack.manual"),OptionDescription.of(text("desc.fastpack")));
        var boxes=option("boxes",magazines,WorkshopSettingsPanel::inWorld,toggle,OptionDescription.of(text("desc.boxes")));
        var tactics=new Live(true,()->inWorld()&&dev.junran.gunworkshop.MagazineReload.enabled(Minecraft.getInstance().player),
                v->PacketDistributor.sendToServer(new dev.junran.gunworkshop.MagazineReload.Setting(v)),WorkshopSettingsPanel::inWorld);
        var tactical=option("tactical",tactics,WorkshopSettingsPanel::inWorld,toggle,OptionDescription.of(text("desc.tactical")));
        var push=option("recoil",recoil,WorkshopSettingsPanel::mayChangeRecoil,toggle,OptionDescription.of(text("desc.recoil")));
        var hip=origin(false);
        var ads=origin(true);
        var originHelp=OptionDescription.of(text("desc.origin"));
        var hipOption=option("hipOrigin",hip,WorkshopSettingsPanel::mayChangeOrigin,toggle,originHelp);
        var adsOption=option("adsOrigin",ads,WorkshopSettingsPanel::mayChangeOrigin,toggle,originHelp);
        var direction=worldRule(MuzzleOrigin.Rule.POINTING);
        var spread=worldRule(MuzzleOrigin.Rule.HIP_SPREAD);
        var directionOption=option("directional",direction,WorkshopSettingsPanel::mayChangeOrigin,toggle,OptionDescription.of(text("desc.directional")));
        var spreadOption=option("hipSpread",spread,WorkshopSettingsPanel::mayChangeOrigin,toggle,OptionDescription.of(text("desc.hipSpread")));
        BooleanSupplier bowEdit=()->inWorld()&&dev.junran.projectiles.BowShaftRules.canEdit(Minecraft.getInstance().level);
        var bowState=new Live(true,()->dev.junran.projectiles.BowShaftRules.display(Minecraft.getInstance().level),
                v->PacketDistributor.sendToServer(new dev.junran.projectiles.BowShaftRules.Request(v?1:0)),bowEdit);
        var bow=option("bowshaft",bowState,bowEdit,toggle,OptionDescription.of(text("desc.bowshaft")));
        var rail=option("sidebar",sidebar,()->true,toggle,OptionDescription.of(text("desc.sidebar")));
        var rarity=option("grades",grades,WorkshopOptions.PACK_SIDEBAR::get,toggle,OptionDescription.of(text("desc.grades")));
        var fallToggle=new Live(true,WorkshopOptions.VISUAL_MAG::get,v->{WorkshopOptions.VISUAL_MAG.set(v);WorkshopOptions.VISUAL_MAG.save();},()->true);
        var falls=option("visualmag",fallToggle,()->true,toggle,OptionDescription.of(text("desc.visualmag")));
        var lifetime=Option.<Integer>createBuilder().name(text("option.magseconds")).description(OptionDescription.of(text("desc.magseconds"))).binding(15,WorkshopOptions.VISUAL_MAG_SECONDS::get,v->{WorkshopOptions.VISUAL_MAG_SECONDS.set(v);WorkshopOptions.VISUAL_MAG_SECONDS.save();}).controller(o->dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder.create(o).range(1,120).step(1).formatValue(v->Component.translatable("junran.mag.seconds",v))).build();
        var bridgePage=ConfigCategory.createBuilder().name(Component.literal("TaCZ × 卓越")).tooltip(Component.literal("读取游戏目录 sbw tacz；注册物品的改动下次启动生效。"));
        var bridgeGroup=OptionGroup.createBuilder().name(Component.literal("枪包读取（重启生效）")).collapsed(false);
        bridgeGroup.option(packFolder());
        bridgeGroup.option(Option.<Boolean>createBuilder().name(Component.literal("启用 TaCZ 枪包接口")).description(OptionDescription.of(Component.literal("原包只读；服务端与客户端使用相同枪包和开关。"))).binding(true,()->dev.junran.gunworkshop.bridge.BridgeFiles.enabled,x->dev.junran.gunworkshop.bridge.BridgeFiles.setting(null,x)).controller(BooleanControllerBuilder::create).build());
        bridgeGroup.option(ButtonOption.createBuilder().name(Component.literal("一键适配已启用的枪包")).text(Component.literal("重新识别"))
            .description(OptionDescription.of(Component.literal("新放入的包会自动识别。需要重新检测时点这里，重启后生效；保留原包、手动设置和已禁用的包。")))
            .action((dev.isxander.yacl3.gui.YACLScreen screen)->{dev.junran.gunworkshop.bridge.BridgeFiles.requestRescan();var mc=Minecraft.getInstance();
                net.minecraft.client.gui.components.toasts.SystemToast.add(mc.getToasts(),net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId.PERIODIC_NOTIFICATION,Component.literal("已安排重新识别"),Component.literal("下次启动后应用到已启用的枪包"));}).build());
        for(var pack:dev.junran.gunworkshop.bridge.BridgeFiles.choices)bridgeGroup.option(Option.<Boolean>createBuilder().name(Component.literal(pack.name())).description(OptionDescription.of(Component.literal((pack.version().isEmpty()?"通用识别（未登记的版本）":"已验证版本 · "+pack.version())+"\n"+pack.file()+" · "+pack.id()))).binding(true,()->!dev.junran.gunworkshop.bridge.BridgeFiles.disabled.contains(pack.id()),x->dev.junran.gunworkshop.bridge.BridgeFiles.setting(pack.id(),x)).controller(BooleanControllerBuilder::create).build());
        bridgePage.group(bridgeGroup.build());
        var editors=PackAuthoring.editors();
        for(var pack:dev.junran.gunworkshop.bridge.BridgeFiles.choices){var guns=dev.junran.gunworkshop.bridge.PackBridge.gunsIn(pack.id());if(guns.isEmpty())continue;
            var group=OptionGroup.createBuilder().name(Component.literal(pack.name()+" · 枪械定义（"+guns.size()+"）")).collapsed(true);
            guns.forEach((id,key)->{var title=Component.translatable(key).getString();
                if(editors!=null){
                    group.option(ButtonOption.createBuilder().name(Component.literal(title+" · 导入工作区")).text(Component.literal("预览与校正")).description(OptionDescription.of(Component.literal("在玩家镜头中对照原作片段、骨架与握点，发布独立扩展。"))).action((dev.isxander.yacl3.gui.YACLScreen parentScreen)->editors.importedGun().open(parentScreen,id,title)).build());
                    group.option(ButtonOption.createBuilder().name(Component.literal(title+" · 第一人称动作")).text(Component.literal("编辑原动作")).description(OptionDescription.of(Component.literal("从本枪已有片段选择动作。设置写入独立扩展，原枪包保留。"))).action((dev.isxander.yacl3.gui.YACLScreen parentScreen)->editors.importedMotion().open(parentScreen,id,title)).build());
                }
                group.option(Option.<dev.junran.gunworkshop.bridge.BridgeProfiles.Pose>createBuilder().name(Component.literal(title+" · 持握")).description(OptionDescription.of(Component.literal(id+" · 自动沿用原包分类；重启生效。"))).binding(dev.junran.gunworkshop.bridge.BridgeProfiles.Pose.AUTO,()->dev.junran.gunworkshop.bridge.BridgeProfiles.value(id),v->dev.junran.gunworkshop.bridge.BridgeProfiles.set(id,v)).controller(o->dev.isxander.yacl3.api.controller.EnumControllerBuilder.create(o).enumClass(dev.junran.gunworkshop.bridge.BridgeProfiles.Pose.class).formatValue(v->Component.literal(v.label))).build());
                group.option(Option.<String>createBuilder().name(Component.literal(title+" · 额外允许的配件")).description(OptionDescription.of(Component.literal("填写原枪包或 superbwarfare: 配件编号，以逗号隔开。留空沿用原包；重启生效。"))).binding("",()->dev.junran.gunworkshop.bridge.BridgeProfiles.allow(id),v->dev.junran.gunworkshop.bridge.BridgeProfiles.allow(id,v)).controller(dev.isxander.yacl3.api.controller.StringControllerBuilder::create).build());});bridgePage.group(group.build());}
        int limit=WorkshopOptions.WORLD.isLoaded()&&WorkshopOptions.ALLOW_THROW_PATH.get()?WorkshopOptions.THROW_PATH_BLOCKS.get():0;
        var guide=motionOption("投掷预览","仅第一人称显示。手边的白弧在末端淡出，碰壁时用小菱形和一段虚线提示首次反弹。"
                +(!inWorld()?"进入世界后读取服务器规则。":limit==0?"服务器已关闭。":"服务器上限："+limit+" 格。"),WorkshopOptions.SHOW_THROW_PATH);
        guide.setAvailable(!inWorld()||limit>0);
        var length=WorkshopOptions.THROW_PREVIEW_LENGTH;
        var guideLength=Option.<Integer>createBuilder().name(Component.literal("预览长度"))
                .description(OptionDescription.of(Component.literal("沿弧线计算总长度，包含反弹后的部分。超过服务器上限时自动缩短。")))
                .binding(length.getDefault(),length::get,v->{length.set(v);length.save();})
                .controller(o->dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder.create(o).range(1,64).step(1)
                        .formatValue(v->Component.literal(v+" 格"+(inWorld()&&limit>0&&v>limit?"（当前 "+limit+" 格）":"")))).build();
        guideLength.setAvailable((!inWorld()||limit>0)&&WorkshopOptions.SHOW_THROW_PATH.get());
        var parkourCamera=motionOption("跑酷翻滚与空翻","跟随 ParCool 的身体旋转。默认关闭，需要安装 ParCool。",WorkshopOptions.PARKOUR_CAMERA);
        parkourCamera.setAvailable(LinkProvider.PARCOOL.available());
        var cameraGroup=OptionGroup.createBuilder().name(Component.literal("第一人称镜头变动")).collapsed(false)
                .option(motionOption("匍匐翻身","开启后侧卧时视野随头部倾斜，仰卧时扶正。默认关闭，第三人称的头部始终随身体翻转。",WorkshopOptions.TURN_CAMERA))
                .option(parkourCamera).build();
        var motionGroup=OptionGroup.createBuilder().name(Component.literal("投掷")).collapsed(false)
                .option(motionOption("投掷默认手动定档","关闭时自动加力，开启时从 2 档起手。两种模式都能滚轮微调，调后保持该档。按住越久，可调上限越高。每枚重新起算。",WorkshopOptions.MANUAL_THROW))
                .option(guide).option(guideLength).build();
        var builder=YetAnotherConfigLib.createBuilder().title(text("title"))
                .category(ConfigCategory.createBuilder().name(text("page.game")).tooltip(text("hint.game")).group(group("player",ammo,push,bow))
                        .group(cameraGroup).group(motionGroup)
                        .group(group("origin",hipOption,adsOption))
                        .group(group("magazines",boxes,packMode)).group(group("tactical",tactical)).group(group("magvisual",falls,lifetime)).build())
                .category(pointing(directionOption,spreadOption))
                .category(ConfigCategory.createBuilder().name(text("page.ui")).tooltip(text("hint.ui"))
                        .group(group("creative",rail,rarity)).build())
                .category(links(bore)).category(bridgePage.build());
        if(editors!=null)builder.category(ConfigCategory.createBuilder().name(Component.literal("枪包制作"))
                .option(ButtonOption.createBuilder().name(Component.literal("枪包快速制作器")).text(Component.literal("打开制作台"))
                        .description(OptionDescription.of(Component.literal("创建本地工程，或编辑已经安装的卓越与 TaCZ 导入武器。")))
                        .action((YACLScreen screen)->editors.home().accept(screen)).build()).build());
        return new YACLScreen(builder.build(),parent){
            @Override public boolean isPauseScreen(){return false;}
            @Override public void tick(){
                guideLength.setAvailable((!inWorld()||limit>0)&&WorkshopOptions.SHOW_THROW_PATH.get());
                tactics.sync();tactical.setAvailable(inWorld());fallToggle.sync();lifetime.setAvailable(WorkshopOptions.VISUAL_MAG.get());
                ammo.setAvailable(inWorld());rarity.setAvailable(WorkshopOptions.PACK_SIDEBAR.get());
                if(bore!=null){bore.setAvailable(LinkProvider.canEditImpact());holes.sync();}
                push.setAvailable(mayChangeRecoil());
                hip.sync();ads.sync();hipOption.setAvailable(mayChangeOrigin());adsOption.setAvailable(mayChangeOrigin());
                direction.sync();spread.sync();directionOption.setAvailable(mayChangeOrigin());spreadOption.setAvailable(mayChangeOrigin());
                packMode.setAvailable(boxOn.getAsBoolean());fastState.sync();boxes.setAvailable(inWorld());magazines.sync();physical.sync();sidebar.sync();grades.sync();recoil.sync();
                super.tick();
            }
        };
    }
}
