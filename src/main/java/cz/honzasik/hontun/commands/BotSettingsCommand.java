package cz.honzasik.hontun.commands;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import cz.honzasik.hontun.bot.BotSettings;
import cz.honzasik.hontun.bot.squad.Squad;
import cz.honzasik.hontun.gui.screen.server.BotSettingsScreen;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.utils.Utils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

public class BotSettingsCommand extends Command {
    public BotSettingsCommand() {
        super("botsettings", "Opens the bot menu, or controls the extra bots on the server you are on.");
    }

    @Override
    public void build(LiteralArgumentBuilder<ClientSuggestionProvider> builder) {
        builder.executes(ctx -> {
            Utils.screenToOpen = new BotSettingsScreen(null, BotSettingsScreen.Section.BOTS);
            return SINGLE_SUCCESS;
        });

        builder.then(literal("join")
            .executes(ctx -> { join(BotSettings.get().joinCount.get()); return SINGLE_SUCCESS; })
            .then(argument("count", IntegerArgumentType.integer(1, Squad.CAP))
                .executes(ctx -> { join(IntegerArgumentType.getInteger(ctx, "count")); return SINGLE_SUCCESS; })));

        builder.then(literal("copymove")
            .then(literal("off").executes(ctx -> { copyOff(); return SINGLE_SUCCESS; }))
            .then(literal("me")
                .executes(ctx -> { follow(null, -1); return SINGLE_SUCCESS; })
                .then(space().executes(ctx -> { follow(null, IntegerArgumentType.getInteger(ctx, "space")); return SINGLE_SUCCESS; })))
            .then(player(true)
                .executes(ctx -> { follow(name(ctx), -1); return SINGLE_SUCCESS; })
                .then(space().executes(ctx -> { follow(name(ctx), IntegerArgumentType.getInteger(ctx, "space")); return SINGLE_SUCCESS; }))));

        builder.then(literal("copyactions")
            .then(literal("on").executes(ctx -> { copyActions(true); return SINGLE_SUCCESS; }))
            .then(literal("off").executes(ctx -> { copyActions(false); return SINGLE_SUCCESS; })));

        builder.then(literal("hostile")
            .then(literal("on").executes(ctx -> { hostile(true); return SINGLE_SUCCESS; }))
            .then(literal("off").executes(ctx -> { hostile(false); return SINGLE_SUCCESS; })));

        builder.then(literal("copychat")
            .then(literal("on").executes(ctx -> { copyChat(true); return SINGLE_SUCCESS; }))
            .then(literal("off").executes(ctx -> { copyChat(false); return SINGLE_SUCCESS; })));

        builder.then(literal("copycommands")
            .then(literal("on").executes(ctx -> { copyCommands(true); return SINGLE_SUCCESS; }))
            .then(literal("off").executes(ctx -> { copyCommands(false); return SINGLE_SUCCESS; })));

        builder.then(literal("send")
            .then(literal("all")
                .then(message().executes(ctx -> { send(-1, StringArgumentType.getString(ctx, "message")); return SINGLE_SUCCESS; })))
            .then(id(false)
                .then(message().executes(ctx -> { send(IntegerArgumentType.getInteger(ctx, "id"), StringArgumentType.getString(ctx, "message")); return SINGLE_SUCCESS; }))));

        builder.then(literal("target")
            .executes(ctx -> { clearTarget(); return SINGLE_SUCCESS; })
            .then(player(false).executes(ctx -> { target(name(ctx)); return SINGLE_SUCCESS; })));

        builder.then(literal("afk")
            .then(literal("near")
                .executes(ctx -> { afkNear(true); return SINGLE_SUCCESS; })
                .then(literal("off").executes(ctx -> { afkNear(false); return SINGLE_SUCCESS; })))
            .then(literal("click")
                .executes(ctx -> { pick(id -> afk(id, true)); return SINGLE_SUCCESS; })
                .then(literal("off").executes(ctx -> { pick(id -> afk(id, false)); return SINGLE_SUCCESS; })))
            .then(id(false)
                .executes(ctx -> { afk(IntegerArgumentType.getInteger(ctx, "id"), true); return SINGLE_SUCCESS; })
                .then(literal("off").executes(ctx -> { afk(IntegerArgumentType.getInteger(ctx, "id"), false); return SINGLE_SUCCESS; }))));

        builder.then(literal("leave")
            .then(literal("all").executes(ctx -> { leaveAll(); return SINGLE_SUCCESS; }))
            .then(literal("near").executes(ctx -> { leave(Squad.nearest()); return SINGLE_SUCCESS; }))
            .then(literal("click").executes(ctx -> { pick(this::leave); return SINGLE_SUCCESS; }))
            .then(id(true).executes(ctx -> { leave(IntegerArgumentType.getInteger(ctx, "id")); return SINGLE_SUCCESS; })));
    }

    private static RequiredArgumentBuilder<ClientSuggestionProvider, Integer> space() {
        return argument("space", IntegerArgumentType.integer(1, 16));
    }

    private static RequiredArgumentBuilder<ClientSuggestionProvider, String> player(boolean shield) {
        return argument("player", StringArgumentType.word())
            .suggests((ctx, sb) -> {
                List<String> names = new ArrayList<>();
                for (String n : Squad.players()) {
                    names.add(shield && (n.equals("off") || n.equals("me")) ? Character.toUpperCase(n.charAt(0)) + n.substring(1) : n);
                }
                return SharedSuggestionProvider.suggest(names, sb);
            });
    }

    private static RequiredArgumentBuilder<ClientSuggestionProvider, Integer> id(boolean queued) {
        return argument("id", IntegerArgumentType.integer(1, Squad.CAP))
            .suggests((ctx, sb) -> {
                List<String> ids = new ArrayList<>();
                for (int id : Squad.ids()) ids.add(String.valueOf(id));
                if (queued) for (int id : Squad.queuedIds()) ids.add(String.valueOf(id));
                return SharedSuggestionProvider.suggest(ids, sb);
            });
    }

    private static RequiredArgumentBuilder<ClientSuggestionProvider, String> message() {
        return argument("message", StringArgumentType.greedyString());
    }

    private static String name(CommandContext<ClientSuggestionProvider> ctx) {
        return StringArgumentType.getString(ctx, "player");
    }

    private void join(int count) {
        int before = Squad.pending();
        String err = Squad.join(count);
        if (err != null) {
            error("%s.", err);
            return;
        }
        int queued = Squad.pending() - before;
        int ms = BotSettings.get().joinDelay.get();
        if (queued == 1) info("(highlight)1(default) bot is joining.");
        else if (ms == 0) info("(highlight)%d(default) bots are joining at once.", queued);
        else info("(highlight)%d(default) bots are joining, one every (highlight)%s(default).", queued, BotSettings.delayText(ms));
    }

    private void copyOff() {
        BotSettings s = BotSettings.get();
        if (s.copyMove.get() == BotSettings.FollowMode.OFF) {
            warning("Copy movement is already off.");
            return;
        }
        s.copyMove.set(BotSettings.FollowMode.OFF);
        info("Copy movement is off, the bots stay where they are.");
    }

    private void follow(String name, int space) {
        BotSettings s = BotSettings.get();
        Minecraft mc = Minecraft.getInstance();
        String me = mc.player == null ? null : mc.player.getGameProfile().name();
        if (name != null && me != null && name.equalsIgnoreCase(me)) name = null;
        if (name != null) {
            if (!Squad.playerName(name)) {
                error("%s is not a valid player name.", name);
                return;
            }
            if (isBot(name)) {
                error("%s is one of your bots.", name);
                return;
            }
        }
        if (space > 0) s.space.set(space);
        int gap = s.space.get();
        String unit = gap == 1 ? "block" : "blocks";
        if (name == null) {
            s.copyMove.set(BotSettings.FollowMode.ME);
            info("The bots follow you and keep a gap of (highlight)%d(default) %s.", gap, unit);
            return;
        }
        String shown = visible(name);
        s.copyPlayer.set(shown == null ? name : shown);
        s.copyMove.set(BotSettings.FollowMode.PLAYER);
        info("The bots follow (highlight)%s(default) and keep a gap of (highlight)%d(default) %s.", s.copyPlayer.get(), gap, unit);
        if (shown == null) warning("%s is not in range, the bots wait until they are.", name);
    }

    private void copyActions(boolean on) {
        BotSettings s = BotSettings.get();
        if (s.copyActions.get() == on) {
            warning("Copy actions is already %s.", on ? "on" : "off");
            return;
        }
        s.copyActions.set(on);
        if (!on) {
            info("Copy actions is off.");
            return;
        }
        info("Copy actions is on, the bots hit what the player hits and mine what they mine.");
        if (s.copyMove.get() == BotSettings.FollowMode.OFF) warning("It only works while copy movement is on.");
    }

    private void hostile(boolean on) {
        BotSettings s = BotSettings.get();
        if (s.hostile.get() == on) {
            warning("Hostile is already %s.", on ? "on" : "off");
            return;
        }
        s.hostile.set(on);
        info(on ? "Hostile is on, the bots go after whoever you hit and whatever hurts you." : "Hostile is off.");
    }

    private void copyChat(boolean on) {
        BotSettings s = BotSettings.get();
        if (s.copyChat.get() == on) {
            warning("Copy chat is already %s.", on ? "on" : "off");
            return;
        }
        s.copyChat.set(on);
        info(on ? "Copy chat is on, the bots send every chat message you send." : "Copy chat is off.");
    }

    private void copyCommands(boolean on) {
        BotSettings s = BotSettings.get();
        if (s.copyCommands.get() == on) {
            warning("Copy commands is already %s.", on ? "on" : "off");
            return;
        }
        s.copyCommands.set(on);
        info(on ? "Copy commands is on, the bots run every command you run, except login commands." : "Copy commands is off.");
    }

    private void send(int id, String text) {
        if (id > 0 && !check(id)) return;
        Squad.Sent r = Squad.send(id > 0 ? List.of(id) : null, text);
        if (r.error() != null) {
            error("%s.", r.error());
            return;
        }
        boolean command = text.strip().startsWith("/");
        if (id > 0) info(command ? "Bot (highlight)%d(default) ran the command." : "Bot (highlight)%d(default) sent the message.", id);
        else info(command ? "(highlight)%d(default) %s the command." : "(highlight)%d(default) %s the message.", r.sent(), r.sent() == 1 ? (command ? "bot ran" : "bot sent") : (command ? "bots ran" : "bots sent"));
        if (r.skipped() > 0) warning("%d %s not send it, the console in .botsettings shows why.", r.skipped(), r.skipped() == 1 ? "bot could" : "bots could");
    }

    private void target(String name) {
        String err = Squad.target(name);
        if (err != null) {
            error("%s.", err);
            return;
        }
        info("The bots go after (highlight)%s(default).", Squad.target());
        if (visible(name) == null) warning("%s is not in range right now.", name);
    }

    private void clearTarget() {
        if (Squad.target() == null) {
            warning("There is no target. Use .botsettings target <player>.");
            return;
        }
        Squad.target(null);
        info("Target cleared.");
    }

    private void afk(int id, boolean on) {
        if (!check(id)) return;
        if (Squad.isAfk(id) == on) {
            warning("Bot %d is already %s.", id, on ? "AFK" : "not AFK");
            return;
        }
        Squad.afk(id, on);
        info(on ? "Bot (highlight)%d(default) is AFK." : "Bot (highlight)%d(default) is back with the others.", id);
    }

    private void afkNear(boolean on) {
        int id = Squad.nearest(!on);
        if (id == -1) {
            error(Squad.size() == 0 ? "You have no bots on this server." : on ? "No bot near you is with the others." : "No AFK bot is near you.");
            return;
        }
        afk(id, on);
    }

    private void leave(int id) {
        if (id == -1) {
            error(Squad.size() == 0 && Squad.pending() == 0 ? "You have no bots on this server." : "No bot is near you.");
            return;
        }
        boolean queued = Squad.queuedIds().contains(id);
        if (!Squad.leave(id)) {
            error("There is no bot with ID %d.", id);
            return;
        }
        info(queued ? "Bot (highlight)%d(default) will not join." : "Bot (highlight)%d(default) is leaving.", id);
    }

    private void leaveAll() {
        int n = Squad.leaveAll();
        if (n == 0) {
            warning("You have no bots on this server.");
            return;
        }
        info("(highlight)%d(default) %s leaving.", n, n == 1 ? "bot is" : "bots are");
    }

    private boolean check(int id) {
        if (id == -1) {
            error(Squad.size() == 0 ? "You have no bots on this server." : "No bot is near you.");
            return false;
        }
        if (!Squad.exists(id)) {
            error("There is no bot with ID %d.", id);
            return false;
        }
        return true;
    }

    private void pick(IntConsumer action) {
        if (Squad.size() == 0) {
            error("You have no bots on this server.");
            return;
        }
        Squad.pick(id -> {
            if (check(id)) action.accept(id);
        });
        info(Squad.pickHint());
    }

    private static boolean isBot(String name) {
        for (Squad.View v : Squad.members()) if (v.name().equalsIgnoreCase(name)) return true;
        return false;
    }

    private static String visible(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        for (AbstractClientPlayer p : mc.level.players()) {
            String n = p.getGameProfile().name();
            if (n.equalsIgnoreCase(name)) return n;
        }
        return null;
    }
}
