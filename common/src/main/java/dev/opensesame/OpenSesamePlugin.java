package dev.opensesame;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PlayerDisconnectedEvent;

public final class OpenSesamePlugin implements VoicechatPlugin {

    @Override
    public String getPluginId() {
        return OpenSesame.MOD_ID;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, event -> {
            VoiceManager voice = OpenSesame.voice();
            if (voice != null)
                voice.onMicrophone(event);
        });
        registration.registerEvent(PlayerDisconnectedEvent.class, event -> {
            VoiceManager voice = OpenSesame.voice();
            if (voice != null)
                voice.onDisconnect(event.getPlayerUuid());
        });
    }
}
