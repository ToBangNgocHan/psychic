/*
 * This file is part of the Psychic client.
 * Inspired by MeteorPlus' Teams module.
 */

package psychic.systems.modules.combat;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.scores.Team;
import psychic.settings.*;
import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;
import psychic.systems.modules.Modules;

public class Teams extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> scoreboardTeam = sgGeneral.add(new BoolSetting.Builder()
        .name("scoreboard-team")
        .description("Treats players on the same scoreboard team as teammates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> displayNameColor = sgGeneral.add(new BoolSetting.Builder()
        .name("name-color")
        .description("Treats players with the same display name color as teammates.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> armorColor = sgGeneral.add(new BoolSetting.Builder()
        .name("armor-color")
        .description("Treats players wearing leather armor with the same dye color as teammates.")
        .defaultValue(false)
        .build()
    );

    public Teams() {
        super(Categories.Combat, "teams", "Detects teammates by scoreboard team, name color, or dyed armor so combat modules ignore them.");
    }

    public static boolean isTeammate(Player other) {
        if (other == null || psychic.Psychic.mc.player == null || other == psychic.Psychic.mc.player) return false;
        Teams module = Modules.get().get(Teams.class);
        return module != null && module.isActive() && module.checkTeammate(other);
    }

    private boolean checkTeammate(Player other) {
        if (scoreboardTeam.get()) {
            Team myTeam = mc.player.getTeam();
            Team otherTeam = other.getTeam();
            if (myTeam != null && myTeam.equals(otherTeam)) return true;
        }

        if (displayNameColor.get()) {
            TextColor myColor = mc.player.getDisplayName().getStyle().getColor();
            TextColor otherColor = other.getDisplayName().getStyle().getColor();
            if (myColor != null && myColor.equals(otherColor)) return true;
        }

        if (armorColor.get()) {
            Integer myDye = getArmorDyeColor(mc.player);
            Integer otherDye = getArmorDyeColor(other);
            if (myDye != null && myDye.equals(otherDye)) return true;
        }

        return false;
    }

    private Integer getArmorDyeColor(Player player) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
            if (dyed != null) return dyed.rgb();
        }
        return null;
    }
}
