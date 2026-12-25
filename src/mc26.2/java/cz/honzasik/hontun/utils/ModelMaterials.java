package cz.honzasik.hontun.utils;

import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.MaterialBaker;

public final class ModelMaterials {
    private ModelMaterials() {}

    public static MaterialBaker of(SpriteLoader.Preparations blocks, SpriteLoader.Preparations items) {
        return new MaterialBaker(blocks.missing()) {
            @Override
            protected Material.Baked bake(Material material) {
                Material.Baked item = bakeForAtlas(material, items);
                return item != null ? item : bakeForAtlas(material, blocks);
            }
        };
    }
}
