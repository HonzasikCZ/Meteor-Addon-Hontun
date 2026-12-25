package cz.honzasik.hontun.copy.item;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.List;

public final class EquipmentScreen extends Screen {
    private static final int BASE_W = 104;
    private static final int PANEL_H = 96;
    private static final int COL_A = 7;
    private static final int COL_B = 79;
    private static final int ROW = 17;
    private static final int WELL_X = 25;
    private static final int WELL_Y = 17;
    private static final int WELL_W = 54;
    private static final int WELL_H = 72;
    private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");
    private static final Identifier HIGHLIGHT_BACK = Identifier.withDefaultNamespace("container/slot_highlight_back");
    private static final Identifier HIGHLIGHT_FRONT = Identifier.withDefaultNamespace("container/slot_highlight_front");
    private boolean renderFailed;

    private record Cell(EquipmentSlot slot, int x, int y, Identifier icon) {}

    private final LivingEntity entity;
    private final List<Cell> cells = new ArrayList<>();
    private boolean body;
    private boolean saddle;
    private FormattedCharSequence titleLine = FormattedCharSequence.EMPTY;
    private int left;
    private int top;
    private int panelW = BASE_W;
    private int offset;
    private Cell hovered;

    EquipmentScreen(LivingEntity entity) {
        super(entity.getDisplayName());
        this.entity = entity;
    }

    @Override
    protected void init() {
        body = canHave(entity, EquipmentSlot.BODY);
        saddle = canHave(entity, EquipmentSlot.SADDLE);
        layout();
        int maxW = Math.max(BASE_W, width - 16);
        panelW = Math.min(Math.max(BASE_W, font.width(title) + 16), maxW);
        List<FormattedCharSequence> lines = font.split(title, panelW - 16);
        titleLine = lines.isEmpty() ? FormattedCharSequence.EMPTY : lines.get(0);
        offset = (panelW - BASE_W) / 2;
        left = (width - panelW) / 2;
        top = (height - PANEL_H) / 2;
    }

    @Override
    public void tick() {
        boolean grow = false;
        if (!body && !entity.getItemBySlot(EquipmentSlot.BODY).isEmpty()) {
            body = true;
            grow = true;
        }
        if (!saddle && !entity.getItemBySlot(EquipmentSlot.SADDLE).isEmpty()) {
            saddle = true;
            grow = true;
        }
        if (grow) layout();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (ItemKeys.COPY.matches(event)) {
            copyHovered();
            return true;
        }
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (ItemKeys.COPY.matchesMouse(event)) {
            copyHovered();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        boolean themed = HontunTheme.restyleEnabled();
        panel(g, themed);
        g.text(font, titleLine, left + 8, top + 6, themed ? 0xFF000000 | HontunTheme.textLight() : 0xFF404040, false);
        int x0 = left + offset;
        well(g, x0 + WELL_X, top + WELL_Y, themed);
        model(g, x0 + WELL_X + 1, top + WELL_Y + 1, mouseX, mouseY);
        hovered = null;
        for (Cell c : cells) {
            int x = x0 + c.x();
            int y = top + c.y();
            frame(g, x, y, themed);
            boolean over = mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18;
            ItemStack stack = entity.getItemBySlot(c.slot());
            if (over) {
                hovered = c;
                g.blitSprite(RenderPipelines.GUI_TEXTURED, HIGHLIGHT_BACK, x - 3, y - 3, 24, 24);
            }
            if (stack.isEmpty()) {
                g.blitSprite(RenderPipelines.GUI_TEXTURED, c.icon(), x + 1, y + 1, 16, 16);
            } else {
                g.item(stack, x + 1, y + 1);
                g.itemDecorations(font, stack, x + 1, y + 1);
            }
            if (over) g.blitSprite(RenderPipelines.GUI_TEXTURED, HIGHLIGHT_FRONT, x - 3, y - 3, 24, 24);
        }
        if (hovered != null) {
            ItemStack stack = entity.getItemBySlot(hovered.slot());
            if (!stack.isEmpty()) g.setTooltipForNextFrame(font, stack, mouseX, mouseY);
        }
    }

    private void copyHovered() {
        ItemStack stack = hovered == null ? ItemStack.EMPTY : entity.getItemBySlot(hovered.slot());
        ItemCopy.INSTANCE.copy(stack, "Hover over an item to copy it.");
    }

    private void layout() {
        cells.clear();
        cells.add(new Cell(EquipmentSlot.HEAD, COL_A, ROW, icon("helmet")));
        cells.add(new Cell(EquipmentSlot.CHEST, COL_A, ROW + 18, icon("chestplate")));
        cells.add(new Cell(EquipmentSlot.LEGS, COL_A, ROW + 36, icon("leggings")));
        cells.add(new Cell(EquipmentSlot.FEET, COL_A, ROW + 54, icon("boots")));
        int y = ROW + 54;
        cells.add(new Cell(EquipmentSlot.OFFHAND, COL_B, y, icon("shield")));
        y -= 18;
        cells.add(new Cell(EquipmentSlot.MAINHAND, COL_B, y, icon("sword")));
        if (body) {
            y -= 18;
            cells.add(new Cell(EquipmentSlot.BODY, COL_B, y, icon("horse_armor")));
        }
        if (saddle) {
            y -= 18;
            cells.add(new Cell(EquipmentSlot.SADDLE, COL_B, y, icon("saddle")));
        }
        hovered = null;
    }

    private void model(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        if (renderFailed) return;
        float scale = Math.max(entity.getScale(), 0.01f);
        float h = entity.getBbHeight() / scale;
        float w = entity.getBbWidth() / scale;
        float offsetY = 0.0625f;
        if (entity instanceof ArmorStand stand && stand.isMarker()) {
            EntityDimensions d = ItemAim.standing(stand);
            h = d.height();
            w = d.width();
            offsetY += h / 2.0f;
        }
        int size = (int) Math.min(30.0f, Math.min(60.0f / Math.max(h, 0.3f), 46.0f / Math.max(w, 0.3f)));
        try {
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, x, y, x + WELL_W - 2, y + WELL_H - 2, Math.max(size, 4), offsetY, mouseX, mouseY, entity);
        } catch (Throwable t) {
            renderFailed = true;
            Hontun.LOG.warn("[Hontun] Could not draw {} in the equipment view: {}", entity.getType(), t.toString());
        }
    }

    private void panel(GuiGraphicsExtractor g, boolean themed) {
        int x0 = left;
        int y0 = top;
        int x1 = left + panelW;
        int y1 = top + PANEL_H;
        if (themed) {
            int edge = HontunTheme.argb(0xCC, HontunTheme.accent());
            g.fill(x0, y0, x1, y1, HontunTheme.argb(0xF2, HontunTheme.base()));
            g.fill(x0, y0, x1, y0 + 1, edge);
            g.fill(x0, y1 - 1, x1, y1, edge);
            g.fill(x0, y0 + 1, x0 + 1, y1 - 1, edge);
            g.fill(x1 - 1, y0 + 1, x1, y1 - 1, edge);
            return;
        }
        g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xFFC6C6C6);
        g.fill(x0 + 1, y0, x1 - 1, y0 + 1, 0xFF000000);
        g.fill(x0 + 1, y1 - 1, x1 - 1, y1, 0xFF000000);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, 0xFF000000);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, 0xFF000000);
        g.fill(x0 + 1, y0 + 1, x1 - 3, y0 + 3, 0xFFFFFFFF);
        g.fill(x0 + 1, y0 + 3, x0 + 3, y1 - 3, 0xFFFFFFFF);
        g.fill(x0 + 3, y1 - 3, x1 - 1, y1 - 1, 0xFF555555);
        g.fill(x1 - 3, y0 + 3, x1 - 1, y1 - 3, 0xFF555555);
    }

    private static void well(GuiGraphicsExtractor g, int x, int y, boolean themed) {
        bevel(g, x, y, WELL_W, WELL_H, themed ? HontunTheme.argb(0xFF, HontunTheme.crust()) : 0xFF000000,
                themed ? 0xFF050506 : 0xFF373737, themed ? HontunTheme.argb(0xFF, HontunTheme.overlay1()) : 0xFFFFFFFF);
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y, boolean themed) {
        if (!themed) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT, x, y, 18, 18);
            return;
        }
        bevel(g, x, y, 18, 18, HontunTheme.argb(0xFF, HontunTheme.crust()), 0xFF050506, HontunTheme.argb(0xFF, HontunTheme.overlay1()));
    }

    private static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int dark, int light) {
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w - 1, y + 1, dark);
        g.fill(x, y, x + 1, y + h - 1, dark);
        g.fill(x + 1, y + h - 1, x + w, y + h, light);
        g.fill(x + w - 1, y + 1, x + w, y + h, light);
    }

    private static Identifier icon(String name) {
        return Identifier.withDefaultNamespace("container/slot/" + name);
    }

    private static boolean canHave(LivingEntity entity, EquipmentSlot slot) {
        if (!entity.getItemBySlot(slot).isEmpty()) return true;
        if (!entity.canUseSlot(slot)) return false;
        Holder<EntityType<?>> type = entity.getType().builtInRegistryHolder();
        for (Item item : BuiltInRegistries.ITEM) {
            Equippable equippable = item.components().get(DataComponents.EQUIPPABLE);
            if (equippable != null && equippable.slot() == slot && equippable.allowedEntities().isPresent()
                    && equippable.canBeEquippedBy(type)) return true;
        }
        return false;
    }
}
