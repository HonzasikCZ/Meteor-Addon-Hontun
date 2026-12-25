package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;

final class PackItem {
    final Look look;
    PackItems.Base base;
    Cmd cmd = Cmd.NONE;
    JsonObject holder, root, node;
    String definition = "", material = "", asset = "", slot = "", space = "", id = "", name = "";
    Component seen;
    PackBlocks.Block block;
    boolean guessed;

    PackItem(Look look) {
        this.look = look;
    }

    boolean flag(String key, boolean fallback) {
        return Json.flag(root, key, fallback);
    }
}
