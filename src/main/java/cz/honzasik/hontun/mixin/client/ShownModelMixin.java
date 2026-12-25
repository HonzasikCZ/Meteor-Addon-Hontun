package cz.honzasik.hontun.mixin.client;

import cz.honzasik.hontun.gui.render.PackModel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ModelManager.class)
public abstract class ShownModelMixin {
    @Inject(method = "getItemModel", at = @At("HEAD"), cancellable = true)
    private void hontun$shown(Identifier id, CallbackInfoReturnable<ItemModel> cir) {
        ItemModel model = PackModel.shown(id);
        if (model != null) cir.setReturnValue(model);
    }
}
