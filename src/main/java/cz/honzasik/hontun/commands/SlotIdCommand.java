package cz.honzasik.hontun.commands;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import cz.honzasik.hontun.utils.SlotId;
import meteordevelopment.meteorclient.commands.Command;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

public class SlotIdCommand extends Command {
    public SlotIdCommand() {
        super("slotid", "Shows the clickslot ID in the tooltip when you hover an inventory slot.");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("on").executes(ctx -> {
            if (SlotId.INSTANCE.enabled()) {
                warning("Slot ID tooltips are already on.");
            } else {
                SlotId.INSTANCE.setEnabled(true);
                info("Slot ID tooltips are on.");
            }
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("off").executes(ctx -> {
            if (!SlotId.INSTANCE.enabled()) {
                warning("Slot ID tooltips are already off.");
            } else {
                SlotId.INSTANCE.setEnabled(false);
                info("Slot ID tooltips are off.");
            }
            return SINGLE_SUCCESS;
        }));

        builder.then(literal("toggle").executes(ctx -> {
            boolean on = SlotId.INSTANCE.toggle();
            info("Slot ID tooltips are %s.", on ? "on" : "off");
            return SINGLE_SUCCESS;
        }));

        builder.executes(ctx -> {
            info("Slot ID tooltips are %s. Use .slotid on, off or toggle.", SlotId.INSTANCE.enabled() ? "on" : "off");
            return SINGLE_SUCCESS;
        });
    }
}
