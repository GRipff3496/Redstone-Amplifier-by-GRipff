package net.gripff.amplifiermod;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Mod configuration: holds the multiplier values used by the AmplifierBlock
 * for each of its four torch positions.
 *
 * The config is registered in AmplifierMod as a COMMON config,
 * so values live in the config file (config/amplifiermod-common.toml)
 * and can be edited by the user without touching the code.
 */
public class Config {

    // Shared builder — all settings below are appended to it in order.
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    /**
     * Each multiplier defines how the amplifier transforms the input signal
     * (multiplied in normal mode, divided in divide mode — see calculateOutput):
     *
     *  - defineInRange(name, defaultValue, min, max) — declares an integer setting:
     *      * if the key is missing in the file, the default value is used;
     *      * if the stored value is outside [1, 15], it is clamped/invalidated;
     *      * IntValue is a live handle — calling .get() always reads the current value,
     *        so config changes are picked up without restarting the game.
     */
    public static final ForgeConfigSpec.IntValue MULTIPLIER_POS_0 = BUILDER
            .comment("Multiplier for torch position 0")
            .defineInRange("multiplier_pos0", 2, 1, 15);

    public static final ForgeConfigSpec.IntValue MULTIPLIER_POS_1 = BUILDER
            .comment("Multiplier for torch position 1")
            .defineInRange("multiplier_pos1", 3, 1, 15);

    public static final ForgeConfigSpec.IntValue MULTIPLIER_POS_2 = BUILDER
            .comment("Multiplier for torch position 2")
            .defineInRange("multiplier_pos2", 5, 1, 15);

    public static final ForgeConfigSpec.IntValue MULTIPLIER_POS_3 = BUILDER
            .comment("Multiplier for torch position 3")
            .defineInRange("multiplier_pos3", 10, 1, 15);

    // Finalizes the builder and produces the spec that Forge validates and
    // loads the config file against. Registered via registerConfig in the mod class.
    public static final ForgeConfigSpec SPEC = BUILDER.build();
}
