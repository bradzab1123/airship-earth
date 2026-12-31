package earthwarpbridge.mixin;

import com.simibubi.create.content.contraptions.AssemblyException;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.simulated_team.simulated.content.blocks.physics_assembler.PhysicsAssemblerBlockEntity;
import earthwarpbridge.ClaimGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(value = PhysicsAssemblerBlockEntity.class, remap = false)
public class PhysicsAssemblerMixin {
    @Unique private UUID earthwarpbridge$by;

    @Inject(method = "assembleOrDisassemble", at = @At("HEAD"))
    private void earthwarpbridge$remember(CallbackInfo ci) {
        this.earthwarpbridge$by = ClaimGuard.takePuller();
    }

    /** Runs when unpacking starts and again when the ship has lined up, so it can't drift onto a claim in between. */
    @Inject(method = "throwDisassemblyExceptions", at = @At("HEAD"))
    private void earthwarpbridge$check(ServerSubLevel ship, CallbackInfo ci) throws AssemblyException {
        ClaimGuard.checkUnpack(ship.getLevel(), ship, this.earthwarpbridge$by);
    }

    @Inject(method = "placeIntoWorld", at = @At(value = "INVOKE",
            target = "Ldev/simulated_team/simulated/util/SimAssemblyHelper;disassembleSubLevel(Lnet/minecraft/world/level/Level;Ldev/ryanhcode/sable/sublevel/SubLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/Rotation;Z)V"))
    private void earthwarpbridge$announce(CallbackInfo ci) {
        ClaimGuard.unpacking(Sable.HELPER.getContaining((PhysicsAssemblerBlockEntity) (Object) this), this.earthwarpbridge$by);
    }
}
