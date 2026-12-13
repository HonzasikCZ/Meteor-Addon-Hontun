package cz.honzasik.hontun.bot;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class BotNames {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String RESOURCE = "/assets/hontun/bot/names.txt";
    private static final int MAX_NAMES = 20_000;
    private static final String[] FIRST = {
        "Quiet", "Swift", "Lucky", "Brave", "Clever", "Sunny", "Misty", "Rusty", "Frosty", "Silver",
        "Golden", "Little", "Happy", "Sleepy", "Mellow", "Wild", "Gentle", "Rapid", "Cosmic", "Amber",
        "Crimson", "Velvet", "Hidden", "Northern", "Paper", "Copper", "Mossy", "Stormy", "Witty", "Calm",
        "Bold", "Shiny", "Dusty", "Snowy", "Lazy", "Merry", "Cozy", "Fuzzy", "Jolly", "Noble"
    };
    private static final String[] SECOND = {
        "Fox", "Otter", "Panda", "Falcon", "Badger", "Raven", "Wolf", "Lynx", "Heron", "Koala",
        "Turtle", "Beaver", "Moose", "Owl", "Ferret", "Puffin", "Gecko", "Bison", "Marten", "Sparrow",
        "Pine", "Maple", "River", "Stone", "Cloud", "Comet", "Pebble", "Acorn", "Willow", "Breeze",
        "Miner", "Crafter", "Builder", "Ranger", "Pilot", "Baker", "Walker", "Rider", "Scout", "Nomad"
    };
    private static volatile List<String> names;

    private BotNames() {
    }

    public static boolean valid(String name) {
        if (name == null) return false;
        int n = name.length();
        if (n < 3 || n > 16) return false;
        for (int i = 0; i < n; i++) {
            if (!isAllowedChar(name.charAt(i))) return false;
        }
        return true;
    }

    public static String random() {
        return random(RANDOM);
    }

    public static String random(Random random) {
        List<String> list = names();
        if (!list.isEmpty()) return list.get(random.nextInt(list.size()));
        for (int attempt = 0; attempt < 32; attempt++) {
            String a = FIRST[random.nextInt(FIRST.length)];
            String b = SECOND[random.nextInt(SECOND.length)];
            String digits = random.nextInt(4) == 0 ? "" : String.valueOf(random.nextInt(100));
            String s = a + b + digits;
            if (valid(s)) return s;
        }
        return "Scout" + (1000 + random.nextInt(9000));
    }

    public static List<String> names() {
        List<String> list = names;
        if (list == null) {
            synchronized (BotNames.class) {
                list = names;
                if (list == null) {
                    list = load();
                    names = list;
                }
            }
        }
        return list;
    }

    private static List<String> load() {
        List<String> out = new ArrayList<>();
        try (InputStream in = BotNames.class.getResourceAsStream(RESOURCE)) {
            if (in == null) return List.of();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null && out.size() < MAX_NAMES) {
                String n = line.strip();
                if (valid(n)) out.add(n);
            }
        } catch (Exception e) {
            return List.of();
        }
        return List.copyOf(out);
    }

    public static boolean isAllowedChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }
}
