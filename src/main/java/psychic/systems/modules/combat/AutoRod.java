/*
 * This file is part of the Psychic client.
 * Inspired by LiquidBounce's ModuleAutoRod.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.PlayerUtils;
import psychic.utils.player.Rotations;

public class AutoRod extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Double> minRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-range")
        .description("Minimum distance to cast the fishing rod.")
        .defaultValue(3.3)
        .range(1.5, 6.0)
        .sliderRange(2.0, 5.0)
        .build()
    );

    private final Setting<Double> maxRange = sgGeneral.add(new DoubleSetting.Builder()
        .name("max-range")
        .description("Maximum distance to cast the fishing rod.")
        .defaultValue(6.8)
        .range(3.0, 12.0)
        .sliderRange(4.0, 10.0)
        .build()
    );

    private final Setting<Integer> retractTicks = sgGeneral.add(new IntSetting.Builder()
        .name("retract-ticks")
        .description("Maximum ticks to keep the rod cast before retracting.")
        .defaultValue(6)
        .range(2, 20)
        .sliderRange(2, 15)
        .build()
    );

    private final Setting<Integer> cooldownTicks = sgGeneral.add(new IntSetting.Builder()
        .name("cooldown")
        .description("Ticks to wait between rod casts.")
        .defaultValue(12)
        .range(2, 40)
        .sliderRange(4, 30)
        .build()
    );

    private final Setting<Double> leadPrediction = sgGeneral.add(new DoubleSetting.Builder()
        .name("lead-prediction")
        .description("Predicts target movement ticks ahead when aiming the rod.")
        .defaultValue(2.5)
        .range(0.0, 6.0)
        .sliderRange(0.0, 5.0)
        .build()
    );

    private final Setting<Boolean> onlyWhileHoldingAttack = sgGeneral.add(new BoolSetting.Builder()
        .name("only-on-combat")
        .description("Only casts while holding attack or when KillAura is actively targeting.")
        .defaultValue(false)
        .build()
    );

    private int castTicks;
    private int cooldown;
    private int prevSlot = -1;
    private boolean castActive;

    public AutoRod() {
        super(Categories.Combat, "rod", "Automatically casts and retracts a fishing rod to start PvP combos (LiquidBounce style).", "auto-rod");
    }

    @Override
    public void onActivate() {
        castTicks = 0;
        cooldown = 0;
        prevSlot = -1;
        castActive = false;
    }

    @Override
    public void onDeactivate() {
        retractAndRestore();
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        if (castActive) {
            castTicks++;
            FishingHook hook = mc.player.fishing;
            boolean hookedEntity = hook != null && hook.getHookedIn() != null;

            if (hookedEntity || hook == null || castTicks >= retractTicks.get()) {
                retractAndRestore();
                cooldown = cooldownTicks.get();
            }
            return;
        }

        if (cooldown > 0) {
            cooldown--;
            return;
        }

        if (mc.player.isUsingItem() || mc.gui.screen() != null) return;

        if (onlyWhileHoldingAttack.get() && !mc.options.keyAttack.isDown()) {
            KillAura ka = psychic.systems.modules.Modules.get().get(KillAura.class);
            if (ka == null || !ka.isActive() || ka.getTarget() == null) return;
        }

        FindItemResult rod = InvUtils.findInHotbar(Items.FISHING_ROD);
        if (!rod.found()) return;

        Player target = findTarget();
        if (target == null) return;

        Vec3 velocity = target.position().subtract(target.xo, target.yo, target.zo);
        Vec3 aimPos = target.position()
            .add(0, target.getBbHeight() * 0.65, 0)
            .add(velocity.scale(leadPrediction.get()));

        double yaw = Rotations.getYaw(aimPos);
        double pitch = Rotations.getPitch(aimPos);

        prevSlot = mc.player.getInventory().getSelectedSlot();
        Rotations.rotate(yaw, pitch, 55, () -> {
            if (mc.player == null || mc.gameMode == null) return;
            InvUtils.swap(rod.slot(), false);
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            mc.player.swing(InteractionHand.MAIN_HAND);
            castActive = true;
            castTicks = 0;
        });
    }

    private void retractAndRestore() {
        if (mc.player != null && mc.gameMode != null && mc.player.fishing != null) {
            FindItemResult rod = InvUtils.findInHotbar(Items.FISHING_ROD);
            if (rod.found()) {
                InvUtils.swap(rod.slot(), false);
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            }
        }
        if (prevSlot != -1 && mc.player != null) {
            InvUtils.swap(prevSlot, false);
            prevSlot = -1;
        }
        castActive = false;
        castTicks = 0;
    }

    private Player findTarget() {
        Player best = null;
        double bestDist = Double.MAX_VALUE;

        for (Player player : mc.level.players()) {
            if (player == mc.player || !player.isAlive() || player.isCreative() || player.isSpectator()) continue;
            if (AntiBot.isBot(player) || !Friends.get().shouldAttack(player) || Teams.isTeammate(player)) continue;
            if (!PlayerUtils.canSeeEntity(player)) continue;

            double dist = mc.player.distanceTo(player);
            if (dist < minRange.get() || dist > maxRange.get()) continue;

            if (dist < bestDist) {
                bestDist = dist;
                best = player;
            }
        }

        return best;
    }

    @Override
    public String getInfoString() {
        return castActive ? "Cast" : null;
    }
}
