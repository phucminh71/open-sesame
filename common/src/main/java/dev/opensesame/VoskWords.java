package dev.opensesame;

import com.sun.jna.Native;
import org.vosk.Model;

final class VoskWords {

    static {
        Native.register(VoskWords.class, "libvosk");
    }

    private VoskWords() {
    }

    static native int vosk_model_find_word(Model model, String word);
}
