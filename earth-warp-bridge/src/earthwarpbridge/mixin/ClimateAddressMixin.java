package earthwarpbridge.mixin;

import java.net.URI;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * CHELSA's old server has refused every file since about 2026-12-30, so Earth Platform 90 to 99 can't load new places.
 * Build 100 has the new address (https://github.com/pirut/earth-platform/pull/465). This does nothing there.
 */
@Mixin(targets = "io.earthplatform.geography.globe.ClimateSource", remap = false)
public class ClimateAddressMixin {
    @Redirect(method = "<clinit>", at = @At(value = "INVOKE", target = "Ljava/net/URI;create(Ljava/lang/String;)Ljava/net/URI;"))
    private static URI earthwarpbridge$movedClimateData(String address) {
        return URI.create(address.replace("https://os.zhdk.cloud.switch.ch/", "https://zhc-c.s3.cloud.switch.ch/"));
    }
}
