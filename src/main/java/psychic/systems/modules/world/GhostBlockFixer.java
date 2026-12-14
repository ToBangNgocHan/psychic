/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' GhostBlockFixer.
 */

package psychic.systems.modules.world;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import psychic.events.world.TickEvent;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.utils.misc.Keybind;

public class GhostBlockFixer extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("range")
        .description("Radius around the player to request block state updates.")
        .defaultValue(3)
        .min(1)
        .sliderRange(1, 5)
        .build()
    );

    private final Setting<Keybind> fixKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("fix-key")
        .description("Keybind to trigger a manual ghost-block resync.")
        .defaultValue(Keybind.none())
        .action(this::syncNearbyBlocks)
        .build()
    );

    private final Setting<Boolean> autoFixOnActivate = sgGeneral.add(new BoolSetting.Builder()
        .name("sync-on-activate")
        .description("Immediately syncs nearby blocks when toggled on and auto-disables.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> autoInterval = sgGeneral.add(new IntSetting.Builder()
        .name("auto-interval")
        .description("Interval in ticks for periodic resync (0 to disable periodic sync).")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 200)
        .build()
    );

    private int ticks;

    public GhostBlockFixer() {
        super(Categories.World, "ghost-block-fixer", "Requests server block updates around you to clear client-side ghost blocks.");
    }

    @Override
    public void onActivate() {
        ticks = 0;
        if (autoFixOnActivate.get()) {
            syncNearbyBlocks();
            if (autoInterval.get() == 0 && !fixKey.get().isSet()) {
                toggle();
            }
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (autoInterval.get() <= 0) return;
        if (++ticks >= autoInterval.get()) {
            ticks = 0;
            syncNearbyBlocks();
        }
    }

    public void syncNearbyBlocks() {
        if (mc.player == null || mc.level == null || mc.getConnection() == null) return;

        BlockPos center = mc.player.blockPosition();
        int r = range.get();
        int count = 0;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = center.offset(dx, dy, dz);
                    mc.getConnection().send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                        pos,
                        Direction.UP
                    ));
                    count++;
                }
            }
        }

        info("Synced (highlight)%d(default) nearby block positions.", count);
    }
}
