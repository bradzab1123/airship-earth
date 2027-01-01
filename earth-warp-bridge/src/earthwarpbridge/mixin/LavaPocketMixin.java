package earthwarpbridge.mixin;

import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Earth Platform drops every fluid that underground features place. Let lava through, for the lava pockets. */
@Mixin(targets = "io.earthplatform.minecraft.cubic.gen.ModOres$OreLevel", remap = false)
public class LavaPocketMixin {
    // The first isEmpty is the block being placed. The second is the block already there, which stays as it was.
    @Redirect(method = "accept", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/level/material/FluidState;isEmpty()Z"))
    private boolean earthwarpbridge$allowLava(FluidState placed) {
        return placed.isEmpty() || placed.is(Fluids.LAVA);
    }
}
