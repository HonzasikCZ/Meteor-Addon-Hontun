package cz.honzasik.hontun.commands;

import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.Rejoin;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.accounts.types.CrackedAccount;
import meteordevelopment.meteorclient.utils.Utils;
import net.minecraft.client.multiplayer.ServerData;
import org.jetbrains.annotations.Nullable;

import static com.mojang.brigadier.arguments.StringArgumentType.word;

public class Reconnect extends Command {
    public Reconnect() {
        super("reconnect", "Reconnects to the server you are playing on, optionally with another name.", "rejoin");
    }

    @Override
    public void build(LiteralArgumentBuilder builder) {
        builder.executes(ctx -> {
            execute(null);
            return SINGLE_SUCCESS;
        });
        builder.then(argument("new_name", word()).executes(ctx -> {
            execute(StringArgumentType.getString(ctx, "new_name"));
            return SINGLE_SUCCESS;
        }));
    }

    private void execute(@Nullable String newName) {
        if (!Utils.canUpdate()) return;

        if (MCUtil.MC.hasSingleplayerServer()) {
            warning("You are in Singleplayer!");
            return;
        }

        if (newName != null) {
            new CrackedAccount(newName).login();
        }

        ServerData server = MCUtil.MC.getCurrentServer();
        if (server == null) {
            warning("No current server entry.");
            return;
        }

        Rejoin.now(server);
    }
}
