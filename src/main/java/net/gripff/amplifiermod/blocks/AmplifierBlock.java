package net.gripff.amplifiermod.blocks;

import net.gripff.amplifiermod.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.jspecify.annotations.Nullable;

/**
 * A redstone amplifier block that reads a signal from one side,
 * multiplies or divides it by a configurable factor, and outputs
 * the result on the opposite side.
 *
 * Block state properties:
 *  - FACING      — horizontal direction the block is oriented to;
 *  - SIGNAL_IN   — whether the input side currently receives a signal;
 *  - MODE        — false = multiply mode, true = divide mode;
 *  - TORCH_POS   — visual position of the torch (0..3), also selects
 *                  which multiplier value from the config is used;
 *  - POWER       — the current output signal strength (0..15).
 */
public class AmplifierBlock extends Block {

    // Which way the block faces. Player-visible orientation, set at placement.
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    // True when the input side has a non-zero signal (used for the particle indicator).
    public static final BooleanProperty SIGNAL_IN = BooleanProperty.create("signal_in");

    // Operation mode: false = multiply the input, true = divide the input.
    public static final BooleanProperty MODE = BooleanProperty.create("mode");

    // Which of the four torch positions the visual indicator is in (0..3).
    public static final IntegerProperty TORCH_POS = IntegerProperty.create("torch_pos", 0, 3);

    // Current computed output signal strength, 0..15.
    public static final IntegerProperty POWER = IntegerProperty.create("power", 0, 15);

    // Flat 2-pixel-high slab shape used for the whole block.
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 2, 16));

    public AmplifierBlock(Properties properties) {
        super(properties);
        // Default state: facing north, no signal, multiply mode, torch in position 0, no power.
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(SIGNAL_IN, false)
                .setValue(MODE, false)
                .setValue(TORCH_POS, 0)
                .setValue(POWER, 0));
    }

    // Registers all state properties so the block can store them in the world.
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SIGNAL_IN, MODE, TORCH_POS, POWER);
    }

    // The block has a fixed flat collision/visual shape regardless of its state.
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    // When placed, orient the block to the horizontal direction the player is looking at.
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        return this.defaultBlockState().setValue(FACING, facing);
    }

    // The block emits redstone power, so it counts as a signal source.
    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    /**
     * Redstone wire connects to this block only from the two sides parallel
     * to its facing axis (front and back). A null direction means the wire
     * is directly above/below — always allow that case.
     */
    @Override
    protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos, @Nullable Direction direction) {
        if (direction == null) {
            return true;
        }
        Direction facing = state.getValue(FACING);
        return direction == facing || direction == facing.getOpposite();
    }

    // On placement (not on rotation by pistons), compute the initial output power.
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && !state.is(oldState.getBlock())) {
            recompute(level, pos, state);
        }
    }

    // Any neighbour change (power update, block added/removed) triggers a re-evaluation.
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
                                   Orientation orientation, boolean movedByPiston) {
        if (!level.isClientSide()) {
            recompute(level, pos, state);
        }
        super.neighborChanged(state, level, pos, neighborBlock, orientation, movedByPiston);
    }

    /**
     * Recalculates the output power for this block:
     *  1. Reads the signal entering from the side opposite to FACING (the input side).
     *  2. Falls back to a "strong" signal check if the weak one is zero.
     *  3. Applies the multiplier/divisor for the current torch position and mode.
     *  4. Writes the new POWER/SIGNAL_IN values back only if they actually changed,
     *     to avoid unnecessary block updates.
     */
    private static void recompute(Level level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        Direction inputSide = facing.getOpposite();
        BlockPos inputPos = pos.relative(inputSide);

        // Weak signal first; if it's zero, check for a strong (direct) signal.
        int inputSignal = level.getSignal(inputPos, inputSide);
        if (inputSignal == 0) {
            inputSignal = level.getDirectSignal(inputPos, inputSide);
        }

        int multiplier = getMultiplier(state.getValue(TORCH_POS));
        int outputSignal = calculateOutput(inputSignal, multiplier, state.getValue(MODE));

        boolean signalIn = inputSignal > 0;
        // Only write state if something actually changed — prevents update loops.
        if (state.getValue(POWER) != outputSignal || state.getValue(SIGNAL_IN) != signalIn) {
            BlockState newState = state.setValue(POWER, outputSignal).setValue(SIGNAL_IN, signalIn);
            level.setBlock(pos, newState, Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);
        }
    }

    /**
     * Right-click interaction (empty hand):
     *  - Shift + right-click  → toggle MODE (multiply/divide), with a click sound;
     *  - plain right-click    → cycle TORCH_POS 0 → 1 → 2 → 3 → 0.
     * After the state change, the output is recalculated immediately.
     */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        // Visual-only handling on the client; actual logic runs on the server.
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        BlockState newState = player.isShiftKeyDown()
                ? state.cycle(MODE)
                : state.cycle(TORCH_POS);

        // Play a distinct click sound when the mode is toggled.
        if (player.isShiftKeyDown()) {
            boolean newMode = !state.getValue(MODE);
            level.playSound(null, pos,
                    newMode ? SoundEvents.STONE_BUTTON_CLICK_ON : SoundEvents.STONE_BUTTON_CLICK_OFF,
                    SoundSource.BLOCKS, 0.5F, 1.0F);
        }

        // Persist the new state and notify neighbours so redstone updates.
        level.setBlock(pos, newState, Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);

        // Re-evaluate the output, since multiplier/mode may have changed.
        recompute(level, pos, newState);

        return InteractionResult.CONSUME;
    }

    /**
     * Emits the stored POWER value only through the output side
     * (the side the block faces). All other sides return 0.
     */
    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        if (side == state.getValue(FACING).getOpposite()) {
            return state.getValue(POWER);
        }
        return 0;
    }

    // Strong (direct) power — same behaviour as getSignal, needed for repeaters/comparators to read it.
    @Override
    public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        if (side == state.getValue(FACING).getOpposite()) {
            return state.getValue(POWER);
        }
        return 0;
    }

    /**
     * Client-side particle animation, called randomly every tick.
     * Shows a redstone dust particle:
     *  - on the input indicator spot when a signal is coming in;
     *  - on the mode indicator spot when divide mode is active.
     * Particle positions are defined in local block coordinates and rotated
     * to match the block's facing direction.
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        boolean signalIn = state.getValue(SIGNAL_IN);
        boolean modeOn   = state.getValue(MODE);

        // Nothing to show if there's no signal and we're in multiply mode.
        if (!signalIn && !modeOn) {
            return;
        }

        Direction facing = state.getValue(FACING);
        int torchPos = state.getValue(TORCH_POS);

        // Torch indicator moves along the Z axis depending on its position (0..3).
        double[] torchZ = {0.2, 0.4, 0.6, 0.8};

        // Local (pre-rotation) coordinates of the two indicator spots.
        double localX1 = 0.5;   // input indicator, centred
        double localZ1 = torchZ[torchPos];
        double localX2 = 0.8;   // mode indicator, offset to one side
        double localZ2 = 0.8;
        double localY  = 0.5;

        // Rotate local offsets to world space based on facing.
        double[] p1 = rotateLocal(localX1, localZ1, facing);
        double[] p2 = rotateLocal(localX2, localZ2, facing);

        double wy = pos.getY() + localY;

        // Input signal indicator particle.
        if (signalIn) {
            level.addParticle(DustParticleOptions.REDSTONE,
                    pos.getX() + p1[0], wy, pos.getZ() + p1[1],
                    0.0, 0.0, 0.0);
        }

        // Divide-mode indicator particle.
        if (modeOn) {
            level.addParticle(DustParticleOptions.REDSTONE,
                    pos.getX() + p2[0], wy, pos.getZ() + p2[1],
                    0.0, 0.0, 0.0);
        }
    }

    /**
     * Rotates a local (x, z) point around the block centre (0.5, 0.5)
     * so that it aligns with the block's facing direction.
     * SOUTH = identity, NORTH = 180°, EAST/WEST = ±90°.
     *
     * param x local X coordinate (0..1)
     * param z local Z coordinate (0..1)
     * param facing the block's facing direction
     * return rotated coordinates as {x, z}
     */
    private static double[] rotateLocal(double x, double z, Direction facing) {
        double cx = 0.5, cz = 0.5;
        // Translate so the block centre is at the origin.
        double dx = x - cx;
        double dz = z - cz;
        double nx, nz;
        // Apply rotation per facing, then translate back to block space
        switch (facing) {
            case SOUTH -> { nx =  dx; nz =  dz; } // no rotation
            case NORTH -> { nx = -dx; nz = -dz; } // 180°
            case EAST  -> { nx =  dz; nz = -dx; } // 90° clockwise
            case WEST  -> { nx = -dz; nz =  dx; } // 90° counter-clockwise
            default    -> { nx =  dx; nz =  dz; } // fallback, shouldn't happen
        }
        return new double[]{ nx + cx, nz + cz };
    }

    /**
     * Returns the multiplier value for the given torch position,
     * read from the mod's config (one value per position 0..3).
     */
    private static int getMultiplier(int torchPos) {
        return switch (torchPos) {
            case 0 -> Config.MULTIPLIER_POS_0.get();
            case 1 -> Config.MULTIPLIER_POS_1.get();
            case 2 -> Config.MULTIPLIER_POS_2.get();
            case 3 -> Config.MULTIPLIER_POS_3.get();
            default -> 1; // Safety fallback: shouldn't be reachable (TORCH_POS is bounded 0..3).
        };
    }

    /**
     * Computes the output signal from the input:
     *  - multiply mode: input * multiplier;
     *  - divide mode:   input / multiplier (integer division).
     * Zero or negative multipliers always yield 0.
     * The result is clamped to the valid redstone range 0..15.
     */
    private static int calculateOutput(int inputSignal, int multiplier, boolean divideMode) {
        if (multiplier <= 0) {
            return 0;
        }
        int result = divideMode ? inputSignal / multiplier : inputSignal * multiplier;
        return Mth.clamp(result, 0, 15);
    }
}
