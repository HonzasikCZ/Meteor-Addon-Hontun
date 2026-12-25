package cz.honzasik.hontun.copy.item;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

import java.util.Arrays;

public final class ItemKeys {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("hontun", "hontun"));
    public static final KeyMapping COPY = new KeyMapping("key.hontun.copy_item", InputConstants.KEY_Z, CATEGORY);
    public static final KeyMapping SHOW = new KeyMapping("key.hontun.show_equipment", InputConstants.KEY_K, CATEGORY);

    private ItemKeys() {}

    public static KeyMapping[] apply(KeyMapping[] mappings) {
        for (KeyMapping m : mappings) {
            if (m == COPY) return mappings;
        }
        KeyMapping[] out = Arrays.copyOf(mappings, mappings.length + 2);
        out[mappings.length] = COPY;
        out[mappings.length + 1] = SHOW;
        return out;
    }

    static boolean drain(KeyMapping key) {
        boolean pressed = false;
        while (key.consumeClick()) pressed = true;
        return pressed;
    }
}
