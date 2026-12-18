package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.mojang.blaze3d.platform.InputConstants;
import dev.junran.gunworkshop.BallisticShields;
import dev.junran.gunworkshop.RoundLoading;
import dev.junran.gunworkshop.WorkshopAbilities;
import dev.junran.gunworkshop.MuzzleOrigin;
import dev.junran.gunworkshop.WorkshopLaser;
import dev.junran.gunworkshop.WorkshopStock;
import com.atsuishio.superbwarfare.data.gun.GunData;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.client.settings.KeyModifier;
import net.minecraftforge.common.MinecraftForge;
import dev.junran.forge.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class WorkshopControls {
    private static final String CATEGORY="key.categories.junran_gun_workshop";
    private static final KeyMapping SETTINGS=new KeyMapping("key.junran_gun_workshop.abilities",KeyConflictContext.IN_GAME,
            KeyModifier.ALT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_Y,CATEGORY);
    private static final KeyMapping STOCK=new KeyMapping("key.junran_gun_workshop.stock",KeyConflictContext.IN_GAME,
            KeyModifier.ALT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_B,CATEGORY);
    private static final KeyMapping LASER=new KeyMapping("key.junran_gun_workshop.laser",KeyConflictContext.IN_GAME,
            KeyModifier.ALT,InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_L,CATEGORY);
    private static final KeyMapping FLOURISH=new KeyMapping("key.junran_gun_workshop.flourish",GLFW.GLFW_KEY_KP_9,CATEGORY);
    private static LocalPlayer owner;
    private static Item item;
    private static int slot,ticks;
    private static boolean held,sideSent;
    private static LocalPlayer poseOwner;
    private static int poseSlot;
    private static long poseStart;
    public static boolean sideRequested(net.minecraft.world.entity.player.Player p,net.minecraft.world.item.ItemStack gun){
        return sideSent && poseOwner==p && poseSlot==p.getInventory().selected && poseStart==WorkshopAbilities.started(gun) && WorkshopAbilities.raised(p,gun);
    }
    public static boolean usesGesture(net.minecraft.world.entity.player.Player p){
        return !p.isPassenger() && !BallisticShields.paired(p) && WorkshopAbilities.raised(p,p.getMainHandItem());
    }
    private static void updateGesture(Minecraft mc){
        var p=mc.player;
        if(p==null || !WorkshopAbilities.raised(p,p.getMainHandItem())){poseOwner=null;sideSent=false;return;}
        var stack=p.getMainHandItem();
        int selected=p.getInventory().selected;
        long start=WorkshopAbilities.started(stack);
        if(p!=poseOwner || selected!=poseSlot || start!=poseStart){
            poseOwner=p;poseSlot=selected;poseStart=start;sideSent=WorkshopAbilities.displayOnly(p,stack);
        }
        boolean on=mc.screen==null && mc.isWindowActive() && !p.isSpectator() && p.isAlive()
                && !p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK.get()) && usesGesture(p) && mc.options.keyUse.isDown();
        if(sideSent!=on){sideSent=on;PacketDistributor.sendToServer(new WorkshopAbilities.Side(selected,start,on));}
    }
    private WorkshopControls(){}
    public static void register(IEventBus bus){
        StudioLean.register();
        PointingReticle.register(bus);
        StudioBowInput.register();
        bus.addListener((RegisterKeyMappingsEvent e)->{e.register(SETTINGS);e.register(FLOURISH);e.register(LASER);e.register(STOCK);e.register(BridgeInspect.KEY);});
        MinecraftForge.EVENT_BUS.addListener(WorkshopControls::tick);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGHEST,(net.minecraftforge.client.event.RenderHandEvent e)->{
            var p=Minecraft.getInstance().player;
            if(p!=null && WorkshopAbilities.raised(p,p.getMainHandItem()) && (e.getHand()==InteractionHand.MAIN_HAND || e.getItemStack().isEmpty()))e.setCanceled(true);
        });
    }

    // Vanilla already checked the binding, current screen and spectator state here.
    public static boolean deferDrop(LocalPlayer p,boolean all){
        if(all || !(p.getMainHandItem().getItem() instanceof GunItem))return false;
        if(!held){
            held=true;owner=p;slot=p.getInventory().selected;item=p.getMainHandItem().getItem();ticks=0;
        }
        return true;
    }

    private static void tick(ClientTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        BridgeInspect.tick();
        var mc=Minecraft.getInstance();
        while(SETTINGS.consumeClick())if(mc.player!=null && mc.screen==null)mc.setScreen(settings(null));
        while(FLOURISH.consumeClick())if(mc.player!=null && mc.screen==null && mc.player.getMainHandItem().is(RoundLoading.REVOLVERS))
            send(mc.player,false);
        while(LASER.consumeClick())if(mc.player!=null&&mc.screen==null&&GunItem.isHeldWeapon(mc.player.getMainHandItem())){
            var uuid=GunData.from(mc.player.getMainHandItem()).getUuid();
            if(uuid!=null)PacketDistributor.sendToServer(new WorkshopLaser.Toggle(mc.player.getInventory().selected,uuid));
        }
        while(STOCK.consumeClick())if(mc.player!=null&&mc.screen==null&&GunItem.isHeldWeapon(mc.player.getMainHandItem())&&WorkshopStock.spec(mc.player.getMainHandItem())!=null){
            var uuid=GunData.from(mc.player.getMainHandItem()).getUuid();
            if(uuid!=null)PacketDistributor.sendToServer(new WorkshopStock.Cycle(mc.player.getInventory().selected,uuid));
        }
        updateGesture(mc);
        if(!held)return;
        boolean down=mc.options.keyDrop.isDown();
        if(mc.player!=owner || mc.screen!=null || !mc.isWindowActive() || owner!=null && (owner.getInventory().selected!=slot || owner.getMainHandItem().getItem()!=item))owner=null;
        if(owner!=null && down && ++ticks>=8){send(owner,true);owner=null;}
        if(!down){
            if(owner!=null && owner.drop(false))owner.swing(InteractionHand.MAIN_HAND);
            held=false;owner=null;
        }
    }
    private static void send(LocalPlayer p,boolean toss){
        PacketDistributor.sendToServer(new WorkshopAbilities.Gesture(p.getInventory().selected,BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()),toss));
    }

    public static Screen settings(Screen parent){
        if(net.minecraftforge.fml.ModList.get().isLoaded("yet_another_config_lib_v3"))return WorkshopSettingsPanel.open(parent);
        return new AbilitiesScreen(parent);
    }
    public static final class AbilitiesScreen extends Screen {
        private Button source,holes,recoil,tactical,hipOrigin,adsOrigin;
        private final java.util.Map<MuzzleOrigin.Rule,Button> worldButtons=new java.util.EnumMap<>(MuzzleOrigin.Rule.class);
        private final Screen parent;
        public AbilitiesScreen(){this(null);}
        public AbilitiesScreen(Screen parent){super(Component.translatable("key.junran_gun_workshop.abilities"));this.parent=parent;}
        @Override public void onClose(){minecraft.setScreen(parent);}
        private Component label(){
            return Component.translatable(WorkshopAbilities.physical(minecraft.player)?"junran_gun_workshop.supply.physical":"junran_gun_workshop.supply.native");
        }
        private static final String CFG="junran_gun_workshop.config.";
        private Button local(int x,int y,int w,String key,net.minecraftforge.common.ForgeConfigSpec.BooleanValue value){
            java.util.function.Supplier<Component> text=()->Component.translatable(key).append(": ").append(Component.translatable(value.get()?"options.on":"options.off"));
            return addRenderableWidget(Button.builder(text.get(),b->{value.set(!value.get());value.save();b.setMessage(text.get());})
                    .bounds(x,y,w,20).build());
        }
        @Override protected void init(){
            int top=height/2-103;
            source=addRenderableWidget(Button.builder(label(),b->{
                PacketDistributor.sendToServer(new WorkshopAbilities.Supply(!WorkshopAbilities.physical(minecraft.player)));
            }).bounds(width/2-125,top,250,20).build());
            addRenderableWidget(Button.builder(Component.translatable("junran_gun_workshop.panel.group.magazines"),b->minecraft.setScreen(new MagazineRules(this))).bounds(width/2-125,top+23,122,20).build());
            tactical=addRenderableWidget(Button.builder(Component.empty(),b->PacketDistributor.sendToServer(new dev.junran.gunworkshop.MagazineReload.Setting(!dev.junran.gunworkshop.MagazineReload.enabled(minecraft.player)))).bounds(width/2+2,top+23,123,20).build());
            tactical.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("junran_gun_workshop.panel.desc.tactical")));
            addRenderableWidget(Button.builder(Component.translatable("junran_gun_workshop.panel.group.magvisual"),b->minecraft.setScreen(new MagazineVisualOptions(this))).bounds(width/2+2,top+46,123,20).build());
            local(width/2-125,top+46,122,CFG+"packSidebar",dev.junran.gunworkshop.WorkshopOptions.PACK_SIDEBAR);
            local(width/2-125,top+69,250,CFG+"packGrades",dev.junran.gunworkshop.WorkshopOptions.PACK_GRADES);
            recoil=addRenderableWidget(Button.builder(Component.empty(),b->{
                PacketDistributor.sendToServer(new dev.junran.gunworkshop.WorkshopRecoilOption.Request(
                        dev.junran.gunworkshop.WorkshopRecoilOption.enabled(minecraft.level)?0:1));
            }).bounds(width/2-125,top+92,250,20).build());
            recoil.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("junran_gun_workshop.panel.desc.recoil")));
            refreshRecoil();
            PacketDistributor.sendToServer(new dev.junran.gunworkshop.WorkshopRecoilOption.Request(-1));
            hipOrigin=originButton(width/2-125,top+115,false);
            adsOrigin=originButton(width/2+2,top+115,true);
            for(var rule:MuzzleOrigin.Rule.values()){
                var button=addRenderableWidget(Button.builder(Component.empty(),b->PacketDistributor.sendToServer(
                        rule.set(!rule.enabled(minecraft.level)))).bounds(width/2-125+127*rule.ordinal(),top+138,123,20).build());
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("junran_gun_workshop.panel.desc."+rule.key)));
                worldButtons.put(rule,button);
            }
            PacketDistributor.sendToServer(new MuzzleOrigin.Request(0));
            holes=addRenderableWidget(Button.builder(Component.empty(),b->{
                if(!LinkProvider.canEditImpact())return;
                int flags=LinkProvider.holeFlags();
                PacketDistributor.sendToServer(new dev.junran.gunworkshop.BlockHoles.Request((flags&4)==0?1:0));
            }).bounds(width/2-125,top+161,250,20).build());
            addRenderableWidget(Button.builder(Component.translatable("junran.link.title"),b->minecraft.setScreen(new LinkOptions(this))).bounds(width/2-125,top+184,250,20).build());
            refreshHoles();
            if(LinkProvider.HOLES.available())PacketDistributor.sendToServer(new dev.junran.gunworkshop.BlockHoles.Request(-1));
            addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(width/2-50,top+207,100,20).build());
            tick();
        }
        private Button originButton(int x,int y,boolean zoom){
            var button=addRenderableWidget(Button.builder(Component.empty(),b->PacketDistributor.sendToServer(
                    new MuzzleOrigin.Request(zoom,!MuzzleOrigin.enabled(minecraft.level,zoom)))).bounds(x,y,123,20).build());
            button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("junran_gun_workshop.panel.desc.origin")));
            return button;
        }
        private void refreshOrigin(Button button,boolean zoom){
            if(!zoom)worldButtons.forEach((rule,b)->{
                b.active=MuzzleOrigin.editable(minecraft.level);
                b.setMessage(Component.translatable("junran_gun_workshop.panel.option."+rule.key)
                        .append(": ").append(Component.translatable(rule.enabled(minecraft.level)?"options.on":"options.off")));
            });
            button.active=MuzzleOrigin.editable(minecraft.level);
            button.setMessage(Component.translatable("junran_gun_workshop.panel.option."+(zoom?"adsOrigin":"hipOrigin"))
                    .append(": ").append(Component.translatable(MuzzleOrigin.enabled(minecraft.level,zoom)?"options.on":"options.off")));
        }
        private void refreshRecoil(){
            recoil.setMessage(Component.translatable("junran_gun_workshop.panel.option.recoil").append(": ").append(Component.translatable(
                    dev.junran.gunworkshop.WorkshopRecoilOption.enabled(minecraft.level)?"options.on":"options.off")));
            recoil.active=minecraft.player.getPersistentData().getBoolean("JunranCanSetRecoil");
        }
        private void refreshHoles(){
            int f=LinkProvider.holeFlags();
            String state=!LinkProvider.HOLES.installed()?"absent":!LinkProvider.HOLES.available()?"unsupported":
                    (f&8)==0?"waiting":(f&3)==0?"absent":(f&3)==1?"unsupported":(f&4)!=0?"on":"off";
            holes.setMessage(Component.translatable(CFG+"holes."+state));
            holes.active=LinkProvider.canEditImpact();
            var tip=Component.translatable(CFG+"holes.help");
            if((f&3)==2 && (f&16)==0)tip.append("\n").append(Component.translatable(CFG+"holes.locked"));
            if(!tip.equals(holeTip)){holeTip=tip;holes.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tip));}
        }
        private Component holeTip;
        @Override public void tick(){if(minecraft.player!=null){source.setMessage(label());tactical.setMessage(Component.translatable("junran_gun_workshop.panel.group.tactical").append(": ").append(Component.translatable(dev.junran.gunworkshop.MagazineReload.enabled(minecraft.player)?"options.on":"options.off")));refreshHoles();refreshRecoil();refreshOrigin(hipOrigin,false);refreshOrigin(adsOrigin,true);}}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void render(net.minecraft.client.gui.GuiGraphics g,int x,int y,float partial){
            super.render(g,x,y,partial);g.drawCenteredString(font,title,width/2,height/2-116,0xffffff);
            g.drawString(font,Component.translatable(CFG+"integrations"),width/2-124,height/2+36,0xefc56a);
        }
    }
}
