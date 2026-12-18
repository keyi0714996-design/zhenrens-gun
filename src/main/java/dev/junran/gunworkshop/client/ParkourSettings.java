package dev.junran.gunworkshop.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.isxander.yacl3.api.*;
import dev.isxander.yacl3.api.controller.*;
import dev.isxander.yacl3.gui.YACLScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import java.util.*;
import dev.junran.gunworkshop.FireRates;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.core.registries.BuiltInRegistries;
import static dev.junran.gunworkshop.WorkshopOptions.*;

/** Optional YACL page. No linkage to ParCool API classes. */
final class ParkourSettings {
    private static Component text(String value){return Component.literal(value);}
    private static Option<Boolean> toggle(String title,String tip,ModConfigSpec.BooleanValue value){
        return Option.<Boolean>createBuilder().name(text(title)).description(OptionDescription.of(text(tip)))
                .binding(value.getDefault(),value::get,v->{value.set(v);value.save();})
                .controller(BooleanControllerBuilder::create).build();
    }
    private static Option<Double> number(String title,ModConfigSpec.DoubleValue value,double max,String tip){
        return Option.<Double>createBuilder().name(text(title)).description(OptionDescription.of(text(tip)))
                .binding(value.getDefault(),value::get,v->{value.set(v);value.save();})
                .controller(o->DoubleFieldControllerBuilder.create(o).range(0.,max)).build();
    }
    private static Option<Double> cost(String title,ModConfigSpec.DoubleValue value){
        return number(title,value,100,"按固定点数计算，再乘负重。提升体力上限不会增加消耗。输入 0 可让这一项免费。");
    }
    private static Option<Integer> speed(String title,ModConfigSpec.IntValue value){
        return Option.<Integer>createBuilder().name(text(title))
            .description(OptionDescription.of(text("仅限单人世界，下次开始动作时生效。100% 使用 ParCool 原加速量；50% 只把额外加速减半。普通移动不变，联机由服务器决定。")))
            .binding(value.getDefault(),value::get,v->{value.set(v);value.save();})
            .controller(o->IntegerSliderControllerBuilder.create(o).range(25,200).step(5).formatValue(v->text(v+"%"))).build();
    }
    private static Option<HandRule> hands(String title,ModConfigSpec.EnumValue<HandRule> rule,String tip){
        return Option.<HandRule>createBuilder().name(text(title))
            .description(OptionDescription.of(text(tip+"\n自动让手：按动作需要暂收物品。要求空手时，持双手物品、两手持物或正在使用物品都算双手占用。")))
            .binding(rule.getDefault(),rule::get,v->{rule.set(v);rule.save();})
            .controller(o->EnumControllerBuilder.create(o).enumClass(HandRule.class).formatValue(v->text(switch(v){
                case STOW->"自动让手";case ONE->"至少空一手";case BOTH->"双手均空";
            }))).build();
    }
    private static final Map<String,String> PRESET=Map.of(
        "crawl","key.keyboard.comma", "hide_in_block","key.keyboard.comma",
        "hang","key.mouse.4", "slide_down","key.mouse.4",
        "dodge","key.mouse.5", "breakfall","key.mouse.5", "horizontal_wall_run","key.mouse.5");
    private static String target(KeyMapping k){
        String name=k.getName();
        return name.startsWith("key.parcool.")?PRESET.get(name.substring(12)):null;
    }
    private static boolean conflict(KeyMapping[] keys,KeyMapping k){
        return !k.isUnbound()&&Arrays.stream(keys).anyMatch(other->!other.getName().startsWith("key.parcool.")&&other.same(k));
    }
    static int rebind(){
        if(!LinkProvider.PARCOOL.available())return 0;
        var m=Minecraft.getInstance();var keys=m.options.keyMappings;
        int changed=0;
        for(var k:keys){
            String key=target(k);
            if(key==null||!k.isDefault()||!conflict(keys,k))continue;
            var next=InputConstants.getKey(key);
            if(Arrays.stream(keys).anyMatch(other->other.getKey().equals(next)&&!key.equals(target(other))))continue;
            k.setDown(false);k.setKey(next);changed++;
        }
        if(changed>0){KeyMapping.resetMapping();m.options.save();}
        return changed;
    }
    private static String bindings(){
        var keys=Minecraft.getInstance().options.keyMappings;
        var lines=new StringJoiner("\n");
        for(var k:keys)if(target(k)!=null)lines.add(Component.translatable(k.getName()).getString()+" · "+k.getTranslatedKeyMessage().getString()+(conflict(keys,k)?"  ⚠":""));
        return lines.toString();
    }
    private static Option<Integer> rate(String name,String id,String tip){
        return rate(name,id,tip,false);
    }
    private static Option<Integer> rate(String name,String id,String tip,boolean impulse){
        return Option.<Integer>createBuilder().name(text(name))
            .description(OptionDescription.of(text(tip+(impulse?"\n每次确认开火额外消耗。0 关闭额外消耗。":"\n0 为免费。重置后按枪型和装备属性自动计算。"))))
            .binding(-1,()->(int)Math.round(FireRates.read(id,-.1,impulse)*10),v->FireRates.put(id,v/10.,impulse))
            .controller(o->IntegerSliderControllerBuilder.create(o).range(-1,1000).step(1)
                .formatValue(v->text(v<0?"自动":v/10.+(impulse?" 点/次":" 点/秒")))).build();
    }
    private static String family(GunHandling f){return Component.translatable("junran_gun_workshop.handling."+f.name().toLowerCase(Locale.ROOT)).getString();}
    private static net.minecraft.client.gui.screens.Screen firing(YACLScreen parent){
        var types=ConfigCategory.createBuilder().name(text("枪型"));
        var items=ConfigCategory.createBuilder().name(text("逐枪"));
        var factors=ConfigCategory.createBuilder().name(text("状态倍率"));
        for(var f:GunHandling.values())types.option(rate(family(f)+" · 默认 "+FireRates.base(f)+" 点/秒",FireRates.key(f),"枪型默认值："+FireRates.base(f)+" 点/秒"));
        var mc=Minecraft.getInstance();var player=mc.player;
        var groups=new TreeMap<String,Map<String,List<Option<Integer>>>>();
        for(var item:BuiltInRegistries.ITEM){
            if(!(item instanceof com.atsuishio.superbwarfare.item.gun.GunItem))continue;
            var stack=player!=null&&player.getMainHandItem().is(item)?player.getMainHandItem():
                    player!=null&&player.getOffhandItem().is(item)?player.getOffhandItem():item.getDefaultInstance();
            if(mc.level!=null&&com.atsuishio.superbwarfare.data.gun.GunData.from(stack).meleeOnly())continue;
            var id=BuiltInRegistries.ITEM.getKey(item);
            String pack=PackBridge.pack(stack);
            String group=player!=null&&(player.getMainHandItem().is(item)||player.getOffhandItem().is(item))?"":
                    pack!=null?PackBridge.label(pack):id.getNamespace().equals("superbwarfare")?"卓越":id.getNamespace();
            String detail=id.toString();
            boolean bow=GunHandling.nativeBow(stack);
            if(mc.level!=null){
                var f=GunHandling.worldFamily(stack);
                var auto=FireRates.resolve(stack,true);
                bow=auto.bow();
                detail+="\n"+family(f)+String.format(Locale.ROOT," · 自动 %.2f 点/秒",auto.rate());
                detail+=bow?"\n拉开按进度计费，维持按当前拉幅计费。松弦不再扣费。":
                        String.format(Locale.ROOT," · 额外 %.2f 点/次\n自动值由重量、后坐动画和射速决定，举枪也计入体力。",auto.impulse());
            }
            String name=stack.getHoverName().getString();
            var row=groups.computeIfAbsent(group,k->new TreeMap<>()).computeIfAbsent(name+" "+id,k->new ArrayList<>());
            row.add(rate(name+(bow?" · 拉弓":" · 持续"),id.toString(),detail));
            if(!bow)row.add(rate(name+" · 单发附加",id.toString(),detail,true));
        }
        groups.forEach((name,options)->{
            var g=OptionGroup.createBuilder().name(text((name.isEmpty()?"当前手持":name)+" · "+options.size())).collapsed(!name.isEmpty());
            options.values().forEach(row->row.forEach(g::option));items.group(g.build());
        });
        String tip="站立静止为 1。姿态、移动、瞄准、架设与负重相乘。快跑替代移动，趴下优先于蹲下。";
        factors.option(number("趴下",FIRE_PRONE,4,tip)).option(number("蹲下",FIRE_CROUCH,4,tip))
            .option(number("移动",FIRE_MOVE,4,tip)).option(number("快跑",FIRE_RUN,4,tip))
            .option(number("瞄准",FIRE_AIM,4,tip)).option(number("已架设",FIRE_REST,4,"卓越确认架设后才生效。"))
            .option(Option.<Integer>createBuilder().name(text("瞄准时恢复速度"))
                .description(OptionDescription.of(text("相对于腰射的自然恢复速度。屏息扣体力时暂停自然恢复，补充体力的道具不受影响。")))
                .binding(AIM_RECOVERY.getDefault(),AIM_RECOVERY::get,v->{AIM_RECOVERY.set(v);AIM_RECOVERY.save();})
                .controller(o->IntegerSliderControllerBuilder.create(o).range(0,100).step(1).formatValue(v->text(v+"%"))).build())
            .option(number("开火总上限（点 / 秒）",FIRE_LIMIT,100,"双手合计、计入负重后封顶。0 不封顶。跑酷和格挡单独结算。"))
            .option(number("持续开火额外倍率",FIRE_FATIGUE,4,"连续 2 秒后逐渐增加，10 秒到达上限。0.5 表示最多多耗 50%。"));
        return YetAnotherConfigLib.createBuilder().title(text("开火体力设置")).category(types.build()).category(items.build())
            .category(factors.build()).save(()->{FIRE_RATES.save();FIRE_IMPULSES.save();}).build().generateScreen(parent);
    }
    static void open(YACLScreen parent){
        if(!LinkProvider.PARCOOL.available())return;
        var config=YetAnotherConfigLib.createBuilder().title(Component.translatable("junran.link.parkour"))
                .category(page()).build();
        Minecraft.getInstance().setScreen(new YACLScreen(config,parent){
            @Override public boolean isPauseScreen(){return false;}
        });
    }
    private enum Hang { DOWN_KEY, TOGGLE, ALWAYS }
    private static Option<Hang> grab(){
        var mc=Minecraft.getInstance();
        var key=Arrays.stream(mc.options.keyMappings).filter(k->k.getName().equals("key.parcool.hang"))
                .map(k->k.getTranslatedKeyMessage().getString()).findFirst().orElse("未绑定");
        return Option.<Hang>createBuilder().name(text("抓边 · "+key))
            .description(OptionDescription.of(text("当前："+dev.junran.projectiles.client.ParCoolStride.climbStatus()+
                "。向墙跳起，抓稳后松开跳跃再按一次攀上。自动抓边不需要侧键。此项会保存到 ParCool 的原生设置。")))
            .binding(Hang.DOWN_KEY,()->Hang.valueOf(dev.junran.projectiles.client.ParCoolStride.hangMode()),
                v->dev.junran.projectiles.client.ParCoolStride.hangMode(v.name()))
            .controller(o->EnumControllerBuilder.create(o).enumClass(Hang.class).formatValue(v->text(switch(v){
                case DOWN_KEY->"按住";case TOGGLE->"切换";case ALWAYS->"自动抓边";
            }))).build();
    }
    private static ConfigCategory page(){
        var m=Minecraft.getInstance();
        String state=LinkProvider.PARCOOL.version()+" · Ctrl+P 切换跑酷";
        var page=ConfigCategory.createBuilder().name(text("跑酷联动")).tooltip(text("ParCool · "+state));
        var action=OptionGroup.createBuilder().name(text("ParCool  /  "+state))
            .option(grab())
            .option(toggle("动作与占手", "按下方规则分配左右手，先进入的低姿态优先。关闭后不限制动作占手。",PARKOUR_HANDS))
            .option(Option.<Integer>createBuilder().name(text("收放过渡"))
                .description(OptionDescription.of(text("每刻 50 毫秒。0 为立即切换，不影响动作判定。")))
                .binding(HAND_TICKS.getDefault(),HAND_TICKS::get,v->{HAND_TICKS.set(v);HAND_TICKS.save();})
                .controller(o->IntegerSliderControllerBuilder.create(o).range(0,10).step(1).formatValue(v->text((v*50)+" ms"))).build())
            .option(number("屏息消耗（点/秒）",BREATH_DRAIN,100,"默认每秒 20 点，按实际屏息时间扣除。耗尽自动松开。设为 0 恢复只减慢回复的旧规则。"))
            .option(Option.<Integer>createBuilder().name(text("免费屏息时恢复速度"))
                .description(OptionDescription.of(text("仅屏息消耗为 0 时生效。50% 表示每秒恢复平时的一半。")))
                .binding(BREATH_RECOVERY.getDefault(),BREATH_RECOVERY::get,v->{BREATH_RECOVERY.set(v);BREATH_RECOVERY.save();})
                .controller(o->IntegerSliderControllerBuilder.create(o).range(1,100).step(1).formatValue(v->text(v+"%"))).build())
            .option(toggle("共用体力", "开启后，卓越与跑酷消耗同一份体力。1 工坊点对应 20 跑酷体力。关闭后各自计算。",PARCOOL))
            .option(Option.<StaminaHud>createBuilder().name(text("体力显示"))
                .description(OptionDescription.of(text("只显示所选的体力条。共用体力时，两种样式显示同一份余量；分开计算时，显示所选模组的体力。停用跑酷时自动使用卓越。")))
                .binding(STAMINA_HUD.getDefault(),STAMINA_HUD::get,v->{STAMINA_HUD.set(v);STAMINA_HUD.save();})
                .controller(o->EnumControllerBuilder.create(o).enumClass(StaminaHud.class)
                    .formatValue(v->text(v==StaminaHud.SBW?"卓越":"跑酷（ParCool）"))).build())
            .option(toggle("开火消耗体力","包括举枪、瞄准恢复、后坐和拉弓。连续开火按有效时间计算，同手重叠不重复扣。双持同时开火按较高消耗加另一手的 25% 计算。",SHOT_STAMINA))
            .option(number("开火消耗倍率",FIRE_MULTIPLIER,8,"默认 2 倍，1 为原消耗。只放大逐枪持续开火和单次附加消耗，仍受每秒总上限约束。举枪、拉弓、屏息与投掷独立计算。"))
            .option(ButtonOption.createBuilder().name(text("开火体力设置")).text(text("枪型 / 逐枪 / 状态"))
                .description(OptionDescription.of(text("逐枪设置持续消耗和单发附加。单次占 0.2 秒，重叠时段只算一次。拉弓按进度与维持时间计算。")))
                .action((YACLScreen parent)->{if(LinkProvider.PARCOOL.available())m.setScreen(firing(parent));}).build())
            .option(number("盾牌每挡 1 点伤害（点）",BLOCK_COST,100,"按实际挡下的伤害与负重计算，未挡住不扣。0 关闭。"))
            .option(number("疲劳晃动系数",FATIGUE_SWAY,8,"体力越少，待机晃动越明显。0 为关闭，屏息时只保留四分之一的额外晃动。"));
        action.option(ButtonOption.createBuilder().name(text("检查键位冲突")).text(text("打开按键设置"))
                .description(OptionDescription.of(text("⚠ 与其他功能共键。\n"+bindings())))
                .action((YACLScreen parent)->m.setScreen(new KeyBindsScreen(parent,m.options))).build());
        action.option(ButtonOption.createBuilder().name(text("错开默认冲突键")).text(text("应用并查看"))
                .description(OptionDescription.of(text("立即保存：爬行和藏身 → 逗号，悬挂和下滑 → 鼠标 4，闪避、翻滚和横墙跑 → 鼠标 5。跳过自定义键和已占用的目标。无侧键请手动分配。")))
                .action((YACLScreen parent)->{rebind();m.setScreen(new KeyBindsScreen(parent,m.options));}).build());
        page.group(action.build());
        page.group(OptionGroup.createBuilder().name(text("移动速度与滑铲"))
            .option(toggle("二段疾跑","疾跑和 ParCool 快跑共用按住键时，按一次正常疾跑，连按两次并按住进入快跑。独立改键或切换式疾跑沿用原设置。",TWO_STAGE_RUN))
            .option(Option.<Integer>createBuilder().name(text("连按间隔"))
                .description(OptionDescription.of(text("从第一次按下到第二次按下的最长时间。每刻 50 毫秒。")))
                .binding(RUN_WINDOW.getDefault(),RUN_WINDOW::get,v->{RUN_WINDOW.set(v);RUN_WINDOW.save();})
                .controller(o->IntegerSliderControllerBuilder.create(o).range(3,12).step(1).formatValue(v->text((v*50)+" ms"))).build())
            .option(toggle("快跑保持收枪姿态","仅限 ParCool 快跑。模型留在手中，开火暂时抬起，停火后回到收枪姿态。须先结束快跑再瞄准。",RUN_STOW))
            .option(number("快跑镜头晃动",RUN_CAMERA,2,"0 关闭额外起伏，1 为默认，2 为两倍。开火时加剧。"))
            .option(number("快跑持枪晃动",RUN_SWAY,2,"控制持枪与动态准心的摆幅，开火时加剧。0 关闭，1 为默认，2 为两倍。"))
            .option(number("滑铲准心摆幅",SLIDE_SWAY,2,"滑铲时的动态准心偏移，结束后平滑收回。0 关闭，1 为默认。"))
            .option(number("飞扑准心摆幅",DIVE_SWAY,2,"随飞扑起落连续变化。0 关闭，1 为默认。"))
            .option(toggle("快跑时按潜行滑铲","只在地面快跑时触发，按住维持，松开退出。普通疾跑仍可下蹲；切换式潜行保留原键。跑酷爬行键仍可用。",RUN_SLIDE))
            .option(speed("快跑额外加速",RUN_BONUS)).option(speed("快游额外加速",SWIM_BONUS)).build());
        page.group(OptionGroup.createBuilder().name(text("动作需要的空手"))
            .option(hands("抓边与攀上",CLIMB_HANDS,"按悬挂键抓边，再按跳跃攀上。两步使用同一规则。"))
            .option(hands("翻越障碍",VAULT_HANDS,"在触发翻越前检查手部占用。"))
            .option(hands("悬吊、爬杆与滑索",OVERHEAD_HANDS,"默认双手都空才能开始。"))
            .option(hands("滑铲",SLIDE_HANDS,"滑铲保留物品模型，只能操作单手物品。双持时主手可用，副手负责平衡，结束后恢复双持；双手物品只能拿着。"))
            .option(hands("主动翻滚",ROLL_HANDS,"方向键配合 ParCool 闪避键。落地受身仍由 ParCool 判定。"))
            .option(toggle("携枪翻滚","单把适配枪械或复合弓随身体收拢，第一人称下收。翻滚时盾移到背上，结束后回到原手。",ROLL_CARRY))
            .option(toggle("单手攀爬时保留持物","挂墙或爬上平台时，空手支撑，持枪手可在同侧 180° 内开火，不能换弹。其他物品暂停使用。关闭时暂收物品。",KEEP_CARRY)).build());
        String weight="每件装备的负重点数。双手装备采用卓越计算后的实际重量，含配件。";
        page.group(OptionGroup.createBuilder().name(text("装备负重"))
            .option(number("每点额外消耗 (%)",LOAD_COST,20,"同时影响跑酷与工坊动作，最高增加 100%。设为 0 关闭。"))
            .option(number("护甲 / 件",ARMOR_WEIGHT,50,weight)).option(number("盾牌",SHIELD_WEIGHT,50,weight))
            .option(number("背部饰品",BACK_WEIGHT,50,weight)).option(number("其他饰品 / 件",ACCESSORY_WEIGHT,50,weight)).build());
        page.group(OptionGroup.createBuilder().name(text("动作消耗  /  固定点数"))
            .option(number("投掷基础消耗 / 次",THROW_COST,100,"左键扔，右键轻抛，蹲下时不切换。轻抛按 75% 计算，再按力度和负重结算。只在实际出手后扣一次，0 关闭。"))
            .option(cost("飞扑 / 次",DIVE_COST)).option(cost("盾击 / 次",BASH_COST)).option(cost("近战 / 次",MELEE_COST))
            .option(cost("探头 / 刻",PEEK_COST)).option(cost("匍匐移动 / 刻",CRAWL_COST)).build());
        return page.build();
    }
}
