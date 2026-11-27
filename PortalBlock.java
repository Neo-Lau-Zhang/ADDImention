package dev.adddi;

import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;

/**
 * Portal surface block. The {@link #HIDDEN} property lets a portal keep its teleport
 * behaviour while rendering an invisible surface (a BlockDisplay then shows the
 * configured "door block" texture instead).
 */
public class PortalBlock extends Block {
    public static final BooleanProperty HIDDEN = BooleanProperty.of("hidden");

    public PortalBlock(AbstractBlock.Settings settings) {
        super(settings);
        setDefaultState(getDefaultState().with(HIDDEN, false));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(HIDDEN);
    }
}
