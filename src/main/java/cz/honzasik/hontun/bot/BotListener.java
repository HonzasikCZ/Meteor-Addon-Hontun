package cz.honzasik.hontun.bot;

import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

final class BotListener implements InvocationHandler {
    final BotClient bot;
    final BotConnection connection;
    final BotPhase phase;
    private final ConnectionProtocol protocol;

    private BotListener(BotClient bot, BotConnection connection, BotPhase phase, ConnectionProtocol protocol) {
        this.bot = bot;
        this.connection = connection;
        this.phase = phase;
        this.protocol = protocol;
    }

    static ClientLoginPacketListener login(BotClient bot, BotConnection connection) {
        return make(ClientLoginPacketListener.class, new BotListener(bot, connection, BotPhase.LOGIN, ConnectionProtocol.LOGIN));
    }

    static ClientConfigurationPacketListener configuration(BotClient bot, BotConnection connection) {
        return make(ClientConfigurationPacketListener.class, new BotListener(bot, connection, BotPhase.CONFIGURATION, ConnectionProtocol.CONFIGURATION));
    }

    static ClientGamePacketListener play(BotClient bot, BotConnection connection) {
        return make(ClientGamePacketListener.class, new BotListener(bot, connection, BotPhase.PLAY, ConnectionProtocol.PLAY));
    }

    private static <T> T make(Class<T> type, BotListener handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        if (args != null && args.length == 1 && args[0] instanceof Packet<?> packet && method.getReturnType() == void.class) {
            bot.dispatch(this, packet);
            return null;
        }
        switch (name) {
            case "isAcceptingMessages":
            case "shouldHandleMessage":
                return connection.open();
            case "flow":
                return PacketFlow.CLIENTBOUND;
            case "protocol":
                return protocol;
            case "onDisconnect":
                return null;
            case "onPacketError":
                if (args != null && args.length == 2 && args[1] instanceof Throwable t) {
                    bot.packetFailed(connection, args[0] instanceof Packet<?> p ? p : null, t);
                }
                return null;
            case "createDisconnectionInfo":
                return new DisconnectionDetails(args != null && args.length > 0 && args[0] instanceof Component c ? c : Component.literal("Disconnected"));
            case "fillCrashReport":
            case "fillListenerSpecificCrashDetails":
                return null;
            case "hashCode":
                return System.identityHashCode(proxy);
            case "equals":
                return args != null && args.length == 1 && proxy == args[0];
            case "toString":
                return "HontunBot[" + phase + "]";
            default:
                break;
        }
        if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
        return zero(method.getReturnType());
    }

    private static Object zero(Class<?> type) {
        if (!type.isPrimitive() || type == void.class) return null;
        if (type == boolean.class) return Boolean.FALSE;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == char.class) return (char) 0;
        return null;
    }
}
