/*
 * This file is part of Psychic (https://github.com/ToBangNgocHan/psychic).
 * Inspired by RusherHack's MultiTask module.
 */

package psychic.systems.modules.player;

import psychic.systems.modules.Categories;
import psychic.systems.modules.Module;

public class MultiTask extends Module {
    public MultiTask() {
        super(Categories.Player, "multi-task", "Allows attacking entities and mining blocks while eating or using items.", "multitask");
    }
}
