package cz.honzasik.hontun.gui.render;

import cz.honzasik.hontun.utils.ModelMaterials;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDiscovery;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.client.resources.model.cuboid.ItemModelGenerator;
import net.minecraft.client.resources.model.cuboid.MissingCuboidModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Vector3fc;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public final class PackModel {
    private static final Identifier SHOWN = Identifier.fromNamespaceAndPath("hontun", "shown");
    private static final FileToIdConverter FILES = FileToIdConverter.json("models");
    private static final int MAX_FILE = 2 << 20, MAX_PARENTS = 48;
    private static ItemModel shown;

    private PackModel() {}

    public static ItemModel shown(Identifier id) {
        return id == SHOWN ? shown : null;
    }

    public static ItemStack stack(Identifier id) throws IOException {
        Map<Identifier, UnbakedModel> files = new HashMap<>();
        for (Identifier at = id; at != null && !files.containsKey(at) && files.size() < MAX_PARENTS; ) {
            try {
                CuboidModel model = read(at);
                files.put(at, model);
                at = model.parent();
            } catch (FileNotFoundException e) {
                if (files.isEmpty()) throw e;
                break;
            }
        }
        ModelDiscovery models = new ModelDiscovery(files, MissingCuboidModel.missingModel());
        models.addSpecialModel(ItemModelGenerator.GENERATED_ITEM_MODEL_ID, new ItemModelGenerator());
        models.addRoot(to -> to.markDependency(id));
        Baker baker = new Baker(models.resolve(), models.missingModel(), ModelMaterials.of(atlas(AtlasIds.BLOCKS), atlas(AtlasIds.ITEMS)), new Shared());
        shown = new CuboidItemModelWrapper.Unbaked(id, Optional.empty(), List.of()).bake(new ItemModel.BakingContext(baker, null, null, null, null, null), new Matrix4f());
        ItemStack stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.ITEM_MODEL, SHOWN);
        return stack;
    }

    private static CuboidModel read(Identifier id) throws IOException {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(FILES.idToFile(id))) {
            byte[] data = in.readNBytes(MAX_FILE + 1);
            if (data.length > MAX_FILE) throw new IOException("too big");
            return CuboidModel.fromStream(new StringReader(new String(data, StandardCharsets.UTF_8)));
        }
    }

    private static SpriteLoader.Preparations atlas(Identifier id) {
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(id);
        return new SpriteLoader.Preparations(0, 0, 0, atlas.missingSprite(), new Sprites(atlas), CompletableFuture.completedFuture(null));
    }

    private static final class Sprites extends AbstractMap<Identifier, TextureAtlasSprite> {
        private final TextureAtlas atlas;

        Sprites(TextureAtlas atlas) {
            this.atlas = atlas;
        }

        @Override
        public TextureAtlasSprite get(Object id) {
            TextureAtlasSprite sprite = atlas.getSprite((Identifier) id);
            return sprite == atlas.missingSprite() ? null : sprite;
        }

        @Override
        public Set<Entry<Identifier, TextureAtlasSprite>> entrySet() {
            return Set.of();
        }
    }

    private static final class Shared implements ModelBaker.Interner {
        private final Map<Object, Object> known = new HashMap<>();

        @Override
        public Vector3fc vector(Vector3fc v) {
            return same(v);
        }

        @Override
        public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo info) {
            return same(info);
        }

        @SuppressWarnings("unchecked")
        private <T> T same(T thing) {
            Object first = known.putIfAbsent(thing, thing);
            return first == null ? thing : (T) first;
        }
    }

    private record Baker(Map<Identifier, ResolvedModel> models, ResolvedModel missing, MaterialBaker materials, Interner interner) implements ModelBaker {
        @Override
        public ResolvedModel getModel(Identifier id) {
            return models.getOrDefault(id, missing);
        }

        @Override
        public BlockStateModelPart missingBlockModelPart() {
            return null;
        }

        @Override
        public <T> T compute(SharedOperationKey<T> key) {
            return key.compute(this);
        }
    }
}
