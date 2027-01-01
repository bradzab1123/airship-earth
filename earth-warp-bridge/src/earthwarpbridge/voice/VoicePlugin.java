// From voicechat-aeronautics-fix by AlphaSucks (MIT, see NOTICE.txt):
// https://github.com/AlphaSuckss/voicechat-aeronautics-fix
package earthwarpbridge.voice;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartingEvent;

/** Simple Voice Chat finds this by its annotation, so nothing here loads without that mod. */
@ForgeVoicechatPlugin
public final class VoicePlugin implements VoicechatPlugin {

    @Override
    public String getPluginId() {
        return "earthwarpbridge";
    }

    @Override
    public void registerEvents(final EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartingEvent.class, this::onServerStarting);
    }

    private void onServerStarting(final VoicechatServerStartingEvent event) {
        if (event.getSocketImplementation() == null) {
            event.setSocketImplementation(new SharedPortSocket());
        }
    }
}
