package earthwarpbridge.mixin;

import com.simibubi.create.content.contraptions.AssemblyException;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper.AssemblyTransform;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.simulated_team.simulated.util.SimAssemblyHelper;
import dev.simulated_team.simulated.util.assembly.SimAssemblyContraption;
import earthwarpbridge.ClaimGuard;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.Collection;

/** Everything that lifts blocks into a ship, or puts them back, goes through these two methods. */
@Mixin(value = SimAssemblyHelper.class, remap = false)
public class SimAssemblyHelperMixin {
    @Redirect(method = "assembleFromSingleBlock", at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/util/assembly/SimAssemblyContraption;getBlocks()Ljava/util/Collection;"))
    private static Collection<BlockPos> earthwarpbridge$check(SimAssemblyContraption found, Level level, BlockPos self, BlockPos start,
                                                               boolean includeStart, boolean includeGlue) throws AssemblyException {
        Collection<BlockPos> blocks = found.getBlocks();
        ClaimGuard.checkLift(level, self, blocks);
        return blocks;
    }

    /** After the list of blocks is complete, before any of them move. Refusing leaves the ship as it was. */
    @Inject(method = "disassembleSubLevel", cancellable = true, locals = LocalCapture.CAPTURE_FAILHARD, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Ldev/simulated_team/simulated/util/SimAssemblyHelper;disassembleAndAddCreateContraptions(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/companion/math/BoundingBox3ic;Ljava/util/Collection;ZLjava/util/List;)V"))
    private static void earthwarpbridge$land(Level level, SubLevel ship, BlockPos anchor, BlockPos goal, Rotation rotation, boolean sound, CallbackInfo ci,
                                             BoundingBox3i bounds, AssemblyTransform transform, ObjectArrayList<BlockPos> blocks, LevelPlot plot) {
        if (ClaimGuard.refusesUnpack(level, ship, goal, transform, blocks)) {
            ci.cancel();
        }
    }
}
