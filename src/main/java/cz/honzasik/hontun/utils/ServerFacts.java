package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.modules.AnticheatDetect;
import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.serverlog.LogModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

public final class ServerFacts {
    public record Facts(String name, String address, int hop, int server, long since, String software, String version, String proxy,
                        String anticheat, String confidence, String source, boolean anticheatDone, int plugins, boolean scanned,
                        String softwareConfidence, String versionSource) {
        public boolean named() {
            return LogModel.named(anticheat);
        }

        public String serverLabel() {
            return server > 1 || server == 1 && (hop > 1 || !proxy.isEmpty()) ? "Server " + server : "";
        }
    }

    private static final long EVERY_MS = 1_000L;

    private static Facts last;
    private static long lastAt;
    private static int lastHop;

    private ServerFacts() {}

    public static Facts now() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return last;
        ServerData data = mc.getCurrentServer();
        HopTracker.Hop hop = HopTracker.current();
        if (mc.level == null || mc.isLocalServer() || data == null || hop == null) {
            last = null;
            return null;
        }
        long now = System.currentTimeMillis();
        if (last != null && now - lastAt < EVERY_MS && lastHop == hop.number() && last.address().equals(data.ip)) return last;
        lastAt = now;
        lastHop = hop.number();
        last = read(data, hop);
        return last;
    }

    private static Facts read(ServerData data, HopTracker.Hop hop) {
        String software = "", proxy = "", version = "", anticheat = "", confidence = "", source = "", softwareConfidence = "", versionSource = "";
        boolean done = false;
        try {
            ServerSoftware.Result r = ServerSoftware.detect();
            if (r != null) {
                if (LogModel.softwareKnown(r.software())) {
                    software = r.software().strip();
                    softwareConfidence = r.confidence() == null ? "" : r.confidence();
                }
                proxy = r.proxy() == null ? "" : r.proxyInfo() == null ? r.proxy().strip() : r.proxyInfo().label();
            }
        } catch (Throwable ignored) {
        }
        try {
            RealVersion.Report rep = RealVersion.explain(ServerSoftware.realVersionSnapshot());
            RealVersion.Result v = rep == null ? null : rep.result();
            if (v != null && v.range() != null && !v.range().equalsIgnoreCase("unknown")) {
                version = v.range().strip();
                versionSource = v.method() == null ? "" : v.method();
            }
        } catch (Throwable ignored) {
        }
        try {
            AnticheatDetect.Verdict v = AnticheatDetect.COLLECTOR.evaluate(AnticheatDetect.address());
            if (v != null) {
                done = v.done() || System.currentTimeMillis() >= v.deadline();
                if (LogModel.named(v.name())) {
                    anticheat = v.also() != null && LogModel.named(v.also().name()) ? v.name() + ", " + v.also().name() : v.name();
                    confidence = v.confidence() == null ? "" : v.confidence();
                    source = v.source() == null ? "" : v.source();
                }
            }
        } catch (Throwable ignored) {
        }
        LogModel.ServerEntry e = Changes.entry();
        String name = data.name == null || data.name.isBlank() ? data.ip : data.name.strip();
        PluginScanner ps = PluginScanner.INSTANCE;
        return new Facts(name, data.ip, hop.number(), e == null ? 0 : e.index, hop.at(), software, version, proxy, anticheat, confidence,
                source, done, PluginFinds.count(), ps.scanned(), softwareConfidence, versionSource);
    }
}
