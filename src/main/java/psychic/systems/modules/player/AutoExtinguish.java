/*
 * This file is part of the Psychic client.
 * Inspired by meteor-rejects' AutoExtinguish.
 */

package psychic.systems.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.player.FindItemResult;
import psychic.utils.player.InvUtils;
import psychic.utils.player.Rotations;

public class AutoExtinguish extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> pickUpWater = sgGeneral.add(new BoolSetting.Builder()
        .name("pick-up-water")
        .description("Automatically scoops the water back up once extinguished.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> pickupDelay = sgGeneral.add(new IntSetting.Builder()
        .name("pickup-delay")
        .description("Ticks to wait before picking the water back up.")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 20)
        .visible(pickUpWater::get)
        .build()
    );

    private boolean waitingPickup;
    private int pickupTimer;
    private int bucketSlot = -1;

    public AutoExtinguish() {
        super(Categories.Player, "auto-extinguish", "Automatically places a water bucket under your feet when on fire and scoops it back up.");
    }

    @Override
    public void onActivate() {
        waitingPickup = false;
        pickupTimer = 0;
        bucketSlot = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.level.dimension() == Level.NETHER) return;

        if (waitingPickup) {
            if (++pickupTimer >= pickupDelay.get()) {
                waitingPickup = false;
                if (bucketSlot >= 0 && mc.player.getInventory().getItem(bucketSlot).is(Items.BUCKET)) {
                    Rotations.rotate(mc.player.getYRot(), 90, () -> {
                        InvUtils.swap(bucketSlot, true);
                        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                        InvUtils.swapBack();
                    });
                }
                bucketSlot = -1;
            }
            return;
        }

        if (!mc.player.isOnFire() || !mc.player.onGround()) return;

        BlockPos feet = mc.player.blockPosition();
        if (!mc.level.getBlockState(feet).isAir()) return;

        FindItemResult water = InvUtils.findInHotbar(Items.WATER_BUCKET);
        if (!water.found()) return;

        int slot = water.slot();
        Rotations.rotate(mc.player.getYRot(), 90, () -> {
            InvUtils.swap(slot, true);
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            InvUtils.swapBack();
        });

        if (pickUpWater.get()) {
            waitingPickup = true;
            pickupTimer = 0;
            bucketSlot = slot;
        }
    }
}
