/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package psychic.systems.modules.movement.elytrafly;

public enum ElytraFlightModes {
    Vanilla,
    Control,
    GrimControl,
    Firework,
    Packet,
    Pitch40,
    Bounce;

    @Override
    public String toString() {
        return this == GrimControl ? "Grim Control" : super.toString();
    }
}
