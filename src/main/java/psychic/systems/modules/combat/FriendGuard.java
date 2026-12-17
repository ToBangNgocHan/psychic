/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by Anubis Client's FriendGuardModule (https://github.com/4ldenz/Anubis-client), GPL-3.0-only.
 */

package psychic.systems.modules.combat;

import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.world.entity.player.Player;
import psychic.events.entity.player.AttackEntityEvent;
import psychic.events.entity.player.InteractEntityEvent;
import psychic.settings.*;
import psychic.systems.friends.Friends;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class FriendGuard extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> blockAttacks = sgGeneral.add(new BoolSetting.Builder()
        .name("block-attacks")
        .description("Cancels manual and automated melee attacks targeting friends.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> blockInteract = sgGeneral.add(new BoolSetting.Builder()
        .name("block-interact")
        .description("Cancels accidental right-click interactions on friends.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> notifyBlock = sgGeneral.add(new BoolSetting.Builder()
        .name("notify")
        .description("Shows a subtle chat notice when an attack on a friend is blocked.")
        .defaultValue(false)
        .build()
    );

    private long lastNotifyMs;

    public FriendGuard() {
        super(Categories.Combat, "friend-guard", "Prevents accidental melee hits and interactions against your friends.", "no-friendly-fire");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onAttack(AttackEntityEvent event) {
        if (!blockAttacks.get()) return;
        if (event.entity instanceof Player player && Friends.get().isFriend(player)) {
            event.cancel();
            long now = System.currentTimeMillis();
            if (notifyBlock.get() && now - lastNotifyMs > 1500L) {
                lastNotifyMs = now;
                info("Blocked attack on friend (highlight)%s(default).", player.getName().getString());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onInteract(InteractEntityEvent event) {
        if (!blockInteract.get()) return;
        if (event.entity instanceof Player player && Friends.get().isFriend(player)) {
            event.cancel();
        }
    }
}
