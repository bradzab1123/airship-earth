// From voicechat-aeronautics-fix by AlphaSucks (MIT, see NOTICE.txt):
// https://github.com/AlphaSuckss/voicechat-aeronautics-fix
package earthwarpbridge.mixin;

import io.netty.channel.ChannelFuture;
import net.minecraft.server.network.ServerConnectionListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ServerConnectionListener.class)
public interface ServerConnectionListenerAccessor {
    @Accessor("channels")
    List<ChannelFuture> earthwarpbridge$getChannels();
}
