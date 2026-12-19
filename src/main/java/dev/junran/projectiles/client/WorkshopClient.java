package dev.junran.projectiles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.atsuishio.superbwarfare.resource.model.ProjectileModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BakedBedrockModel;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BakedModelInstance;
import dev.junran.projectiles.WorkshopProjectiles;
import dev.junran.projectiles.WorkshopSpear;
import dev.junran.gunworkshop.WorkshopProne;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

public final class WorkshopClient {
    private static boolean shieldKeyHeld;
    private static void shieldKey(Minecraft mc,boolean pressed){
        if(!pressed){shieldKeyHeld=false;return;}
        if(shieldKeyHeld)return;
        shieldKeyHeld=true;
        var p=mc.player;
        var hand=dev.junran.gunworkshop.ShieldBash.hand(p);
        if(hand!=null&&mc.screen==null&&mc.getOverlay()==null&&!ParkourBridge.active(p)
                &&dev.junran.gunworkshop.BallisticShields.canRaise(p,hand)&&SharedStamina.allows(SharedStamina.Action.BASH))
            PacketDistributor.sendToServer(new dev.junran.gunworkshop.ShieldBash.Request());
    }
    public static boolean pairModeBinding(int key,int scan){return ANCHOR.matches(key,scan);}
    private static final int GRIP_TICKS=8;
    private record GripPress(net.minecraft.client.player.LocalPlayer owner,int slot,net.minecraft.world.item.Item item,
                             int start,boolean deferMode){
        boolean valid(Minecraft mc){
            return mc.player==owner && mc.screen==null && mc.getOverlay()==null && mc.isWindowActive()
                    && owner.getInventory().selected==slot && owner.getMainHandItem().is(item)
                    && dev.junran.gunworkshop.GunHandling.canSwitchGrip(owner)
                    && !com.atsuishio.superbwarfare.event.ClientEventHandler.isEditing
                    && !ParkourBridge.active(owner) && !ParkourBridge.slideRig(owner);
        }
    }
    private static GripPress gripPress;
    // Defer only the shared short press. Never replay the full keyboard event (other bindings may share it).
    public static boolean gripKey(InputEvent.Key key){
        if(!pairModeBinding(key.getKey(),key.getScanCode()))return false;
        var mc=Minecraft.getInstance();var p=mc.player;
        boolean shared=com.atsuishio.superbwarfare.init.ModKeyMappings.FIRE_MODE.matches(key.getKey(),key.getScanCode());
        if(key.getAction()==GLFW.GLFW_RELEASE){
            var press=gripPress;gripPress=null;
            if(press!=null&&press.valid(mc)){
                if(p.tickCount-press.start>=GRIP_TICKS)changeGrip(p);
                else if(press.deferMode){
                    com.atsuishio.superbwarfare.tools.MinecraftUtil.sendPacketToServer(
                            new com.atsuishio.superbwarfare.network.message.send.FireModeMessage(false));
                    com.atsuishio.superbwarfare.event.ClientEventHandler.burstFireAmount=0;
                }
            }
            return false;
        }
        if(mc.screen!=null||p==null)return false;
        if(dev.junran.gunworkshop.DualPistols.paired(p)){
            if(key.getAction()==GLFW.GLFW_PRESS&&mc.getOverlay()==null&&mc.isWindowActive()
                    &&ANCHOR.isActiveAndMatches(ANCHOR.getKey()))
                dev.junran.gunworkshop.client.DualPistolView.send(p,dev.junran.gunworkshop.DualPistols.SWITCH);
            return shared;
        }
        if(!dev.junran.gunworkshop.GunHandling.soloPistol(p))return false;
        if(key.getAction()==GLFW.GLFW_PRESS){
            var press=new GripPress(p,p.getInventory().selected,p.getMainHandItem().getItem(),p.tickCount,shared);
            if(!press.valid(mc)||!ANCHOR.isActiveAndMatches(ANCHOR.getKey()))return false;
            gripPress=press;
        }
        return shared;
    }
    private static void changeGrip(net.minecraft.client.player.LocalPlayer p){
        dev.junran.gunworkshop.client.DualPistolView.send(p,dev.junran.gunworkshop.DualPistols.GRIP);
    }
    private static void gripTick(Minecraft mc){
        var press=gripPress;
        if(press==null)return;
        if(!press.valid(mc)||!ANCHOR.isDown()){gripPress=null;return;}
        if(mc.player.tickCount-press.start>=GRIP_TICKS){
            gripPress=null;changeGrip(mc.player);
        }
    }
    private static final net.minecraft.client.KeyMapping ANCHOR=new net.minecraft.client.KeyMapping("key.junran_gun_workshop.anchor",org.lwjgl.glfw.GLFW.GLFW_KEY_N,"key.categories.junran_gun_workshop");
    private static final net.minecraft.client.KeyMapping PRONE=new net.minecraft.client.KeyMapping(
            "key.junran_gun_workshop.prone",GLFW.GLFW_KEY_X,"key.categories.junran_gun_workshop");
    private static final net.minecraft.client.KeyMapping DIVE=new net.minecraft.client.KeyMapping(
            "key.junran_gun_workshop.dive",GLFW.GLFW_KEY_LEFT_ALT,"key.categories.junran_gun_workshop");
    private static final net.minecraft.client.KeyMapping PAINT=new net.minecraft.client.KeyMapping(
            "key.junran_gun_workshop.paint",org.lwjgl.glfw.GLFW.GLFW_KEY_F6,"key.categories.junran_gun_workshop");
    private static boolean checkedPaintKey;
    private static boolean checkedMovementKeys;
    private static net.minecraft.client.player.LocalPlayer altOwner;
    private static int altDirection;
    private static void migrateMovementKeys(net.minecraft.client.Options options){
        if(checkedMovementKeys)return;
        checkedMovementKeys=true;
        var marker=net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("junran-workshop-movement-v2.flag");
        if(java.nio.file.Files.exists(marker))return;
        boolean changed=false;
        for(KeyMapping key:new KeyMapping[]{PRONE,DIVE}){
            int old=key==PRONE?GLFW.GLFW_KEY_COMMA:GLFW.GLFW_KEY_PERIOD;
            if(key.getKeyModifier()==KeyModifier.NONE&&key.matches(old,0)){
                key.setKey(key.getDefaultKey());
                changed=true;
            }
        }
        if(changed){KeyMapping.resetMapping();options.save();}
        try{java.nio.file.Files.createFile(marker);}
        catch(java.io.IOException e){com.mojang.logging.LogUtils.getLogger().warn("Cannot record movement key migration",e);}
    }
    static boolean onFoot(Minecraft mc){
        return mc.screen==null&&mc.getOverlay()==null&&mc.isWindowActive()&&mc.player!=null
                &&mc.player.isAlive()&&!mc.player.isPassenger()&&!mc.player.isSpectator()&&!mc.player.getAbilities().flying
                &&!ParkourBridge.active(mc.player);
    }
    static java.util.function.BooleanSupplier slideRequest=()->false;
    static boolean sameCrawl(KeyMapping other){return PRONE.same(other);}
    static void pronePress(){
        if(onFoot(Minecraft.getInstance())&&!slideRequest.getAsBoolean())
            PacketDistributor.sendToServer(new WorkshopProne.Toggle());
    }
    public static boolean proneKey(int key,int scan){
        return onFoot(Minecraft.getInstance())&&PRONE.matches(key,scan)&&PRONE.isActiveAndMatches(PRONE.getKey());
    }
    private static int direction(Minecraft mc){
        int forward=(mc.options.keyUp.isDown()?1:0)-(mc.options.keyDown.isDown()?1:0);
        int side=(mc.options.keyRight.isDown()?1:0)-(mc.options.keyLeft.isDown()?1:0);
        return (forward+1)*3+side+1;
    }
    private static boolean altBinding(){
        return DIVE.matches(GLFW.GLFW_KEY_LEFT_ALT,0)||DIVE.matches(GLFW.GLFW_KEY_RIGHT_ALT,0);
    }
    private static void sprintPress(Minecraft mc){
        var sprint=mc.options.keySprint;
        // Use the press, not the held/toggle state left over from a running dive.
        // The server may already have received X or Alt before its pose reply arrives.
        if(sprint.isActiveAndMatches(sprint.getKey()))PacketDistributor.sendToServer(new WorkshopProne.Rise());
    }
    // A bare Alt is distinguishable from Alt+Y, Alt+V, etc. only on release.
    private static void movementKey(InputEvent.Key e){
        var mc=Minecraft.getInstance();
        int key=e.getKey(),scan=e.getScanCode();
        if(e.getAction()!=GLFW.GLFW_REPEAT&&com.atsuishio.superbwarfare.init.ModKeyMappings.MELEE.matches(key,scan))
            shieldKey(mc,e.getAction()==GLFW.GLFW_PRESS);
        if(!onFoot(mc)){altOwner=null;return;}
        if(e.getAction()==GLFW.GLFW_PRESS&&proneKey(key,scan)){
            altOwner=null;
            pronePress();
            return;
        }
        if(e.getAction()==GLFW.GLFW_PRESS&&mc.options.keySprint.matches(key,scan))sprintPress(mc);
        if(!altBinding()){altOwner=null;return;}
        if(DIVE.matches(key,scan)){
            if(e.getAction()==GLFW.GLFW_PRESS){
                altOwner=mc.player;
                altDirection=direction(mc);
            }else if(e.getAction()==GLFW.GLFW_RELEASE){
                if(altOwner==mc.player&&SharedStamina.allows(SharedStamina.Action.DIVE)){
                    int now=direction(mc);
                    PacketDistributor.sendToServer(new WorkshopProne.Dive(now==4?altDirection:now));
                }
                altOwner=null;
            }
        }else if(altOwner!=null&&e.getAction()==GLFW.GLFW_PRESS){
            var o=mc.options;
            if(o.keyUp.matches(key,scan)||o.keyDown.matches(key,scan)||o.keyRight.matches(key,scan)||o.keyLeft.matches(key,scan))
                altDirection=direction(mc);
            else if(!o.keySprint.matches(key,scan)&&!o.keyShift.matches(key,scan))altOwner=null;
        }
    }
    private static void migrateConflictingPaintKey(net.minecraft.client.Options options) {
        if(checkedPaintKey)return;
        checkedPaintKey=true;
        if(!PAINT.matches(org.lwjgl.glfw.GLFW.GLFW_KEY_F8,0))return;
        boolean hudConflict=false;
        for(var key:options.keyMappings){
            if(key.matches(org.lwjgl.glfw.GLFW.GLFW_KEY_F6,0))return;
            if(key.getName().equals("key.junran_vehicle_parts.hud_layout") && PAINT.same(key))hudConflict=true;
        }
        if(hudConflict){
            PAINT.setKey(PAINT.getDefaultKey());
            net.minecraft.client.KeyMapping.resetMapping();
            options.save();
        }
    }
    public static void register(net.neoforged.bus.api.IEventBus bus) {
        // Maven treats the four numeric components of ParCool 4.0.2.0 as a qualifier (major=0).
        if(net.neoforged.fml.ModList.get().getModContainerById("parcool")
                .filter(m->m.getModInfo().getVersion().toString().startsWith("4.")).isPresent())ParCoolEvents.register();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.junran.projectiles.ShaftAmmo::tooltip);
        bus.addListener(dev.junran.gunworkshop.client.FoldingChainRenderer::register);
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new ArrowPalette()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(dev.junran.gunworkshop.client.ThrowParts.RELOAD));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(dev.junran.gunworkshop.client.StudioFlightView.RELOAD));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(dev.junran.gunworkshop.client.StudioMountVisibilityView.RELOAD));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.WeaponHudArt()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.WeaponMuzzleArt()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.junran.gunworkshop.client.ImpactTooltip::append);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.junran.gunworkshop.client.StudioFlightView::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.junran.gunworkshop.client.StudioFlightView::cleanup);
        dev.junran.gunworkshop.client.DualPistolView.register(bus);
        dev.junran.gunworkshop.client.MagazineOrderScreen.register(bus);
        dev.junran.gunworkshop.client.WorkshopControls.register(bus);
        bus.addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event)->event.register(
                dev.junran.gunworkshop.ChainMenu.TYPE.get(),dev.junran.gunworkshop.client.ChainScreen::new));
        dev.junran.gunworkshop.client.CylinderInput.register(bus);
        dev.junran.gunworkshop.client.HolsterInput.register(bus);
        dev.junran.gunworkshop.client.ThrowView.register();
        dev.junran.gunworkshop.client.BallisticShieldView.register(bus);
        if(net.neoforged.fml.ModList.get().isLoaded("curios")){
            bus.addListener(dev.junran.gunworkshop.client.HolsterRenderer::layers);
            bus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent e)->e.enqueueWork(
                    dev.junran.gunworkshop.client.HolsterRenderer::register));
        }
        bus.addListener(dev.junran.gunworkshop.client.CrematorEquipment::addLayers);
        dev.junran.gunworkshop.client.CrematorFlame.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(SpearCable::camera);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(dev.junran.gunworkshop.client.ImportedLaserView::render);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered e)->{
            var mc=net.minecraft.client.Minecraft.getInstance();
            if(e.isUseItem()&&e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND&&mc.screen==null){
                var arrow=dev.junran.projectiles.ArrowPickup.selected(mc.player);
                if(arrow!=null){
                    e.setCanceled(true);e.setSwingHand(false);
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.junran.projectiles.ArrowPickup.Pull(arrow.getId()));
                    return;
                }
            }
            if(e.isUseItem() && mc.player!=null && !mc.player.isPassenger() && mc.screen==null
                    && dev.junran.projectiles.FieldLine.nearest(mc.player)!=null) {
                e.setCanceled(true);e.setSwingHand(false);
                if(e.getHand()==net.minecraft.world.InteractionHand.MAIN_HAND)
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.junran.projectiles.FieldLine.Ride());
            }
        });
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) -> e.registerReloadListener(new WorkshopPoses()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) -> e.registerReloadListener(new ModelGrip()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) -> e.registerReloadListener(new WeaponSizes()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e) -> e.registerReloadListener(new WorldPoseSize()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new ThirdPerformance()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.NativeMotionLayers()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.StudioPendants()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.StudioReadouts()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.StudioDrawClips()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.WorldMechanismPlayback()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.PartEffectPlayback()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.BalancePlayback()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(dev.junran.gunworkshop.studio.NativeReloadEvents.CLIENT));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.ReticleArt()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(new dev.junran.gunworkshop.client.HandBindingView()));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent e)->{e.register(ANCHOR);e.register(PRONE);e.register(DIVE);e.register(PAINT);dev.junran.gunworkshop.client.StudioLean.keys(e);});
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(WorkshopClient::movementKey);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Post e)->{
            Minecraft mc=Minecraft.getInstance();
            if(com.atsuishio.superbwarfare.init.ModKeyMappings.MELEE.matchesMouse(e.getButton()))
                shieldKey(mc,e.getAction()==GLFW.GLFW_PRESS);
            if(e.getAction()==GLFW.GLFW_PRESS&&onFoot(mc)&&mc.options.keySprint.matchesMouse(e.getButton()))sprintPress(mc);
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e)->{
            var mc=net.minecraft.client.Minecraft.getInstance();
            dev.junran.gunworkshop.client.SinglePistolView.tick();
            PoseReporter.tick(mc);
            gripTick(mc);
            shieldKey(mc,com.atsuishio.superbwarfare.init.ModKeyMappings.MELEE.isDown());
            while(ANCHOR.consumeClick()) {
                if(mc.screen!=null || mc.player==null)continue;
                var held=dev.junran.gunworkshop.GunHandling.heldStack(mc.player);
                if(dev.junran.gunworkshop.DualPistols.paired(mc.player)){
                    if(ANCHOR.getKey().getType()==com.mojang.blaze3d.platform.InputConstants.Type.MOUSE)
                        dev.junran.gunworkshop.client.DualPistolView.send(mc.player,dev.junran.gunworkshop.DualPistols.SWITCH);
                }
                else if(dev.junran.projectiles.FieldLine.equipped(held))
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.junran.projectiles.FieldLine.Start());
            }
            if(mc.player!=null)migrateMovementKeys(mc.options);
            if(!onFoot(mc))altOwner=null;
            // Keyboard clicks include GLFW_REPEAT. Only mouse rebindings use the click queue.
            while(PRONE.consumeClick())if(onFoot(mc)&&PRONE.getKey().getType()==com.mojang.blaze3d.platform.InputConstants.Type.MOUSE)
                pronePress();
            while(DIVE.consumeClick())if(onFoot(mc)&&!altBinding()&&SharedStamina.allows(SharedStamina.Action.DIVE))
                PacketDistributor.sendToServer(new WorkshopProne.Dive(direction(mc)));
        });
        bus.addListener((net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent e)->e.registerReloadListener(dev.junran.gunworkshop.client.PaintedSkin.RELOAD));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientTickEvent.Post e)->{
            var mc=net.minecraft.client.Minecraft.getInstance();
            if(mc.player!=null)migrateConflictingPaintKey(mc.options);
            while(PAINT.consumeClick())if(mc.player!=null && mc.screen==null && dev.junran.gunworkshop.GunPaint.supported(mc.player.getMainHandItem()))
                mc.setScreen(new dev.junran.gunworkshop.client.GunPaintScreen(mc.player.getMainHandItem()));
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre e)->{
            var mc=net.minecraft.client.Minecraft.getInstance();
            if(e.getScreen() instanceof com.atsuishio.superbwarfare.client.screens.WeaponEditScreen
                    && PAINT.matches(e.getKeyCode(),e.getScanCode()) && mc.player!=null
                    && dev.junran.gunworkshop.GunPaint.supported(mc.player.getMainHandItem())){
                e.setCanceled(true);
                mc.setScreen(new dev.junran.gunworkshop.client.GunPaintScreen(mc.player.getMainHandItem(),true));
            }
        });
        dev.junran.gunworkshop.PaintTransfer.client=dev.junran.gunworkshop.client.PaintLibrary::receive;
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e)->{dev.junran.gunworkshop.client.PaintLibrary.disconnect();dev.junran.gunworkshop.LaunchableCatalog.clear();});
        bus.addListener(dev.junran.gunworkshop.client.ImportedAimMark::register);
        ReelInput.register();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CablePose::beforeSkin);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(CablePose::afterSkin);
        bus.addListener(WorkshopClient::renderers);
        bus.addListener(WorkshopClient::particles);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ProneTurn::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ProneTurn::input);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ProneTurn::camera);
    }
    static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(dev.junran.gunworkshop.bridge.PackBridge.kinetic.get(),ctx->new dev.junran.gunworkshop.client.ImportedBulletRenderer(ctx,null));
        for(var asset:dev.junran.gunworkshop.bridge.PackBridge.bullets)e.registerEntityRenderer(asset.type().get(),ctx->new dev.junran.gunworkshop.client.ImportedBulletRenderer(ctx,asset));
        e.registerEntityRenderer(WorkshopProjectiles.SPENT_GUN.get(),SpentGunRenderer::new);
        e.registerEntityRenderer(WorkshopProjectiles.SPEAR.get(),SpearRenderer::new);
        e.registerEntityRenderer(WorkshopProjectiles.ARROW.get(),BocekArrowRenderer::new);
        e.registerEntityRenderer(WorkshopProjectiles.CABLE_RIDER.get(),RollerRenderer::new);
        e.registerEntityRenderer(WorkshopProjectiles.PLUME.get(),NoopRenderer::new);
    }
    static void particles(RegisterParticleProvidersEvent e) {
        e.registerSpriteSet(WorkshopProjectiles.SMOKE.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new SmokePuff(level,x,y,z,dx,dy,dz,sprites));
        e.registerSpriteSet(WorkshopProjectiles.JET.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new JetFlameParticle(level,x,y,z,dx,dy,dz,sprites,false));
        e.registerSpriteSet(WorkshopProjectiles.SURFACE_JET.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new JetFlameParticle(level,x,y,z,dx,dy,dz,sprites,true));
    }

    private static final class RollerRenderer extends EntityRenderer<dev.junran.projectiles.CableRider>{
        private final net.minecraft.client.renderer.entity.ItemRenderer items;
        RollerRenderer(EntityRendererProvider.Context ctx){super(ctx);items=ctx.getItemRenderer();}
        @Override public ResourceLocation getTextureLocation(dev.junran.projectiles.CableRider r){return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;}
        @Override public void render(dev.junran.projectiles.CableRider r,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
            if(!r.powered())return;
            pose.pushPose();RollerGrip.place(pose,r.tangent(),r.handHeight());
            items.renderStatic(dev.junran.gunworkshop.GunWorkshop.CABLE_ROLLER.toStack(),ItemDisplayContext.NONE,
                light,OverlayTexture.NO_OVERLAY,pose,buffers,r.level(),r.getId());
            pose.popPose();
        }
    }

    private static final class SpearRenderer extends EntityRenderer<WorkshopSpear> {
        private BakedBedrockModel lastModel;
        private BakedModelInstance instance;
        SpearRenderer(EntityRendererProvider.Context context) { super(context); }
        @Override public boolean shouldRender(WorkshopSpear e,net.minecraft.client.renderer.culling.Frustum frustum,double x,double y,double z) {
            if (super.shouldRender(e,frustum,x,y,z)) return true;
            if(e.hasLine() && frustum.isVisible(new net.minecraft.world.phys.AABB(e.position(),e.lineEnd()).inflate(1)))return true;
            var holder=e.level().getEntity(e.tetherOwner());
            return holder!=null && frustum.isVisible(e.getBoundingBox().minmax(holder.getBoundingBox()).inflate(1));
        }
        @Override public void render(WorkshopSpear e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            if (e.hasLine() || e.tetherOwner()>=0) SpearCable.draw(e,partial,pose,buffers,light);
            var ammo = e.ammoId();
            if (ammo == null) return;
            if(dev.junran.projectiles.BowAmmoTypes.utility(ammo)){
                pose.pushPose();
                pose.mulPose(WorkshopSpear.modelRotation(Mth.rotLerp(partial,e.yRotO,e.getYRot()),Mth.rotLerp(partial,e.xRotO,e.getXRot())));
                ArrowPalette.flight(pose,buffers,getTextureLocation(e),light,OverlayTexture.NO_OVERLAY);
                pose.popPose();return;
            }
            var path = ammo.withPath(p -> "models/bedrock/projectile/" + p + ".geo.json");
            var model = ProjectileModelReloadListener.INSTANCE.getModel(path);
            if (model == null) return;
            if (model != lastModel) {
                lastModel = model;
                instance = model.createInstance();
            }
            pose.pushPose();
            pose.mulPose(WorkshopSpear.modelRotation(Mth.rotLerp(partial,e.yRotO,e.getYRot()),Mth.rotLerp(partial,e.xRotO,e.getXRot())));
            instance.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(getTextureLocation(e))), light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        @Override public ResourceLocation getTextureLocation(WorkshopSpear e) {
            if(dev.junran.projectiles.BowAmmoTypes.utility(e.ammoId()))return ArrowPalette.texture(dev.junran.projectiles.BowAmmoTypes.style(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(e.ammoId()).getDefaultInstance()));
            return e.ammoId().withPath(p -> "textures/bedrock/projectile/" + p + ".png");
        }
    }
}
