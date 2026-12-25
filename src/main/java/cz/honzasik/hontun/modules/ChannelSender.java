package cz.honzasik.hontun.modules;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.gui.screen.ActiveLabel;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.SenderReplies;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class ChannelSender extends Module implements ActiveLabel {
    public enum Format {
        Utf8,
        Hex,
        Int32,
        WriteUtf,
        Cory
    }

    private static final int MAX_PAYLOAD = 32767;

    private final SettingGroup sgGeneral = settings.createGroup("General");
    private final SettingGroup sgData = settings.createGroup("Data");
    private final SettingGroup sgSending = settings.createGroup("Sending");

    private final Setting<String> namespace = sgGeneral.add(new StringSetting.Builder()
        .name("Namespace")
        .description("Channel identifier namespace.")
        .defaultValue("plugin")
        .build()
    );

    private final Setting<String> path = sgGeneral.add(new StringSetting.Builder()
        .name("Path")
        .description("Channel identifier path.")
        .defaultValue("cloudsync")
        .build()
    );

    private final Setting<Format> format = sgData.add(new EnumSetting.Builder<Format>()
        .name("Format")
        .description("How the Data field is turned into payload bytes.")
        .defaultValue(Format.Utf8)
        .build()
    );

    private final Setting<String> data = sgData.add(new StringSetting.Builder()
        .name("Data")
        .description("Payload. Utf8: raw text. Hex: hex bytes like 00 03 E8. Int32: 4 big-endian bytes. WriteUtf: JSON array [str/bool/int]. Cory: JSON [className, ...fields], builds a MessagePack cory packet. {self} = your username, {uuid} = random UUID.")
        .defaultValue("{\"message\":\"text\"}")
        .build()
    );

    private final Setting<Integer> count = sgSending.add(new IntSetting.Builder()
        .name("Count")
        .description("Packets sent each time, one right after another. 1 sends a single packet.")
        .defaultValue(1)
        .min(1)
        .max(20000)
        .sliderRange(1, 1000)
        .build()
    );

    private final Setting<Integer> interval = sgSending.add(new IntSetting.Builder()
        .name("Interval")
        .description("Ticks between sends while Auto send is on. Each send is Count packets. 20 ticks = 1 second.")
        .defaultValue(20)
        .min(1)
        .sliderRange(1, 200)
        .build()
    );

    private int timer;

    public ChannelSender() {
        super(Hontun.CATEGORY, "Channel Sender", "Sends your own payload to any plugin channel, once or on repeat.");
    }

    @Override
    public String activeLabel() {
        return "Auto send";
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WButton send = theme.button("Send");
        send.action = () -> send(true, true);
        return send;
    }

    @Override
    public void onActivate() {
        timer = 0;
        if (!send(false, true)) {
            toggle();
            return;
        }
        info("Auto send on: (highlight)%d(default) packet(s) every (highlight)%d(default) tick(s).", count.get(), interval.get());
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++timer < interval.get()) return;
        timer = 0;
        if (!send(false, false)) toggle();
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        if (isActive()) toggle();
    }

    public ChannelPresets.Preset snapshot(String name) {
        return new ChannelPresets.Preset(name, null, namespace.get(), path.get(), format.get(), data.get());
    }

    public void apply(ChannelPresets.Preset preset) {
        if (preset.namespace != null) namespace.set(preset.namespace);
        if (preset.path != null) path.set(preset.path);
        if (preset.format != null) format.set(preset.format);
        if (preset.data != null) data.set(preset.data);
    }

    private boolean send(boolean report, boolean watch) {
        if (MCUtil.getPlayNetHandler() == null) {
            error("Not connected to server");
            return false;
        }

        Identifier channel;
        try {
            channel = Identifier.fromNamespaceAndPath(namespace.get(), path.get());
        } catch (Exception e) {
            error("Invalid channel identifier: %s:%s", namespace.get(), path.get());
            return false;
        }

        byte[] bytes;
        try {
            bytes = buildPayload();
        } catch (Exception e) {
            error("Invalid %s data: %s", format.get(), e.getMessage());
            return false;
        }

        if (bytes.length > MAX_PAYLOAD) {
            error("Payload is %d bytes, the server rejects anything over %d.", bytes.length, MAX_PAYLOAD);
            return false;
        }

        int packets = count.get();
        int sent = 0;
        if (watch) SenderReplies.watch(channel.toString());
        try {
            for (; sent < packets; sent++) {
                MCUtil.sendCustomPayload(channel, bytes);
            }
        } catch (Exception e) {
            if (watch) SenderReplies.clear();
            error("Sending failed after %d packet(s): %s", sent, e.getMessage());
            return false;
        }

        if (report) info("Sent %d packet(s) on (highlight)%s(default) (%d bytes each).", sent, channel, bytes.length);
        return true;
    }

    private byte[] buildPayload() throws IOException {
        String raw = data.get();
        switch (format.get()) {
            case Hex: {
                StringBuilder sb = new StringBuilder();
                for (String token : raw.trim().split("\\s+")) {
                    if (token.isEmpty()) continue;
                    if (token.length() >= 2 && token.charAt(0) == '0' && (token.charAt(1) == 'x' || token.charAt(1) == 'X')) {
                        token = token.substring(2);
                    }
                    for (int i = 0; i < token.length(); i++) {
                        char c = token.charAt(i);
                        boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
                        if (!hex) throw new IllegalArgumentException("'" + c + "' is not a hex digit");
                        sb.append(c);
                    }
                }
                String clean = sb.toString();
                if (clean.length() % 2 != 0) {
                    throw new IllegalArgumentException("odd number of hex digits");
                }
                byte[] out = new byte[clean.length() / 2];
                for (int i = 0; i < out.length; i++) {
                    out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
                }
                return out;
            }
            case Int32: {
                String t = raw.trim();
                boolean neg = t.startsWith("-");
                if (neg || t.startsWith("+")) t = t.substring(1);
                long v;
                if (t.regionMatches(true, 0, "0x", 0, 2)) {
                    v = Long.parseLong(t.substring(2), 16);
                } else {
                    v = Long.parseLong(t, 10);
                }
                if (neg) v = -v;
                if (v < Integer.MIN_VALUE || v > 0xFFFFFFFFL) {
                    throw new IllegalArgumentException("out of 32-bit range");
                }
                int i = (int) v;
                return new byte[] {
                    (byte) (i >>> 24),
                    (byte) (i >>> 16),
                    (byte) (i >>> 8),
                    (byte) i
                };
            }
            case WriteUtf: {
                JsonArray arr = JsonParser.parseString(raw).getAsJsonArray();
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                DataOutputStream dos = new DataOutputStream(baos);
                for (JsonElement el : arr) {
                    if (el.isJsonPrimitive()) {
                        JsonPrimitive p = el.getAsJsonPrimitive();
                        if (p.isBoolean()) {
                            dos.writeBoolean(p.getAsBoolean());
                        } else if (p.isNumber()) {
                            dos.writeInt(p.getAsInt());
                        } else {
                            dos.writeUTF(resolvePlaceholders(p.getAsString()));
                        }
                    } else {
                        dos.writeUTF(resolvePlaceholders(el.getAsString()));
                    }
                }
                return baos.toByteArray();
            }
            case Cory: {
                JsonArray arr = JsonParser.parseString(raw).getAsJsonArray();
                if (arr.isEmpty()) throw new IllegalArgumentException("need at least [className]");
                String className = arr.get(0).getAsString();
                ByteArrayOutputStream inner = new ByteArrayOutputStream();
                mpStr(inner, className);
                UUID pktId = UUID.randomUUID();
                mpInt64(inner, pktId.getMostSignificantBits());
                mpInt64(inner, pktId.getLeastSignificantBits());
                for (int i = 1; i < arr.size(); i++) {
                    JsonElement el = arr.get(i);
                    if (el.isJsonPrimitive()) {
                        JsonPrimitive p = el.getAsJsonPrimitive();
                        if (p.isBoolean()) {
                            inner.write(p.getAsBoolean() ? 0xc3 : 0xc2);
                        } else if (p.isNumber()) {
                            mpInt64(inner, p.getAsLong());
                        } else {
                            mpStr(inner, resolvePlaceholders(p.getAsString()));
                        }
                    }
                }
                byte[] innerBytes = inner.toByteArray();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                UUID reqId = UUID.randomUUID();
                mpInt64(out, reqId.getMostSignificantBits());
                mpInt64(out, reqId.getLeastSignificantBits());
                mpBin(out, innerBytes);
                return out.toByteArray();
            }
            default:
                return resolvePlaceholders(raw).getBytes(StandardCharsets.UTF_8);
        }
    }

    private String resolvePlaceholders(String s) {
        if (s.contains("{self}")) s = s.replace("{self}", mc.player.getGameProfile().name());
        if (s.contains("{uuid}")) s = s.replace("{uuid}", UUID.randomUUID().toString());
        return s;
    }

    private static void mpStr(ByteArrayOutputStream out, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        if (b.length <= 31) {
            out.write(0xa0 | b.length);
        } else if (b.length <= 255) {
            out.write(0xd9);
            out.write(b.length);
        } else {
            out.write(0xda);
            out.write(b.length >>> 8);
            out.write(b.length);
        }
        out.write(b, 0, b.length);
    }

    private static void mpInt64(ByteArrayOutputStream out, long v) {
        out.write(0xd3);
        for (int shift = 56; shift >= 0; shift -= 8) out.write((int) (v >>> shift));
    }

    private static void mpBin(ByteArrayOutputStream out, byte[] data) {
        if (data.length <= 255) {
            out.write(0xc4);
            out.write(data.length);
        } else {
            out.write(0xc5);
            out.write(data.length >>> 8);
            out.write(data.length);
        }
        out.write(data, 0, data.length);
    }
}
