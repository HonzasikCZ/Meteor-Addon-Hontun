package cz.honzasik.hontun.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import cz.honzasik.hontun.modules.ChannelPresets;
import cz.honzasik.hontun.modules.ChannelSender;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.List;

public class ChannelSenderCommand extends Command {
    public ChannelSenderCommand() {
        super("channelsender", "Save and load Channel Sender presets (channel and data).");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.then(literal("preset")
            .then(literal("save").then(argument("name", StringArgumentType.word()).executes(ctx -> {
                ChannelSender m = module();
                if (m == null) return SINGLE_SUCCESS;
                String name = StringArgumentType.getString(ctx, "name");
                ChannelPresets.INSTANCE.put(m.snapshot(name));
                info("Saved preset (highlight)%s(default).", name);
                return SINGLE_SUCCESS;
            })))
            .then(literal("load").then(argument("name", StringArgumentType.word())
                .suggests((ctx, sb) -> SharedSuggestionProvider.suggest(ChannelPresets.INSTANCE.names(), sb))
                .executes(ctx -> {
                    ChannelSender m = module();
                    if (m == null) return SINGLE_SUCCESS;
                    String name = StringArgumentType.getString(ctx, "name");
                    ChannelPresets.Preset p = ChannelPresets.INSTANCE.get(name);
                    if (p == null) {
                        error("No preset named %s.", name);
                        return SINGLE_SUCCESS;
                    }
                    m.apply(p);
                    info("Loaded preset (highlight)%s(default) - %s:%s.", name, p.namespace, p.path);
                    return SINGLE_SUCCESS;
                })))
            .then(literal("delete").then(argument("name", StringArgumentType.word())
                .suggests((ctx, sb) -> SharedSuggestionProvider.suggest(ChannelPresets.INSTANCE.names(), sb))
                .executes(ctx -> {
                    String name = StringArgumentType.getString(ctx, "name");
                    if (ChannelPresets.INSTANCE.remove(name)) info("Deleted preset (highlight)%s(default).", name);
                    else warning("No preset named %s.", name);
                    return SINGLE_SUCCESS;
                })))
            .then(literal("list").executes(ctx -> {
                List<ChannelPresets.Preset> all = ChannelPresets.INSTANCE.all();
                if (all.isEmpty()) {
                    info("No presets saved.");
                    return SINGLE_SUCCESS;
                }
                info("Presets:");
                for (ChannelPresets.Preset p : all) {
                    if (p.description != null && !p.description.isEmpty()) {
                        info("(highlight)%s(default): %s:%s [%s] - %s", p.name, p.namespace, p.path, p.format, p.description);
                    } else {
                        info("(highlight)%s(default): %s:%s [%s]", p.name, p.namespace, p.path, p.format);
                    }
                }
                return SINGLE_SUCCESS;
            })));
    }

    private ChannelSender module() {
        ChannelSender m = (ChannelSender) Modules.get().get(ChannelSender.class);
        if (m == null) error("Channel Sender module not found.");
        return m;
    }
}
