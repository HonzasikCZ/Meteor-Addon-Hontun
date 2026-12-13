package cz.honzasik.hontun.bot;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AuthText {
    static final int CAP = 600;

    enum Label { REGISTER, LOGIN, CAPTCHA, TWO_FACTOR, EMAIL, OTHER }

    record Cmd(Label kind, String label, int passwords, boolean email, boolean code) {
        int passwordsOr(int fallback) {
            return passwords <= 0 ? fallback : Math.min(2, passwords);
        }
    }

    static final class Read {
        final String folded;
        Cmd register, login;
        String captchaCode;
        boolean twoFactor, captchaHint, captchaOk, captchaWrong, verified;
        boolean success, alreadyLogged, wrongPassword, notRegistered, alreadyRegistered;
        boolean mismatch, rule, disabled, maxAccounts, wait, usage, email;
        boolean weakRegister, weakLogin;

        Read(String folded) {
            this.folded = folded;
        }

        boolean result() {
            return success || alreadyLogged || wrongPassword || notRegistered || alreadyRegistered || mismatch || rule || disabled || maxAccounts || wait || email;
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            if (register != null) sb.append("register:").append(register.passwords()).append(register.email() ? "+email" : "").append(register.code() ? "+code" : "").append('/').append(register.label()).append(' ');
            if (login != null) sb.append("login:").append(login.passwords()).append(login.code() ? "+code" : "").append('/').append(login.label()).append(' ');
            if (captchaCode != null) sb.append("captcha=").append(captchaCode).append(' ');
            flag(sb, twoFactor, "2fa");
            flag(sb, captchaHint, "captchaHint");
            flag(sb, captchaOk, "captchaOk");
            flag(sb, captchaWrong, "captchaWrong");
            flag(sb, verified, "verified");
            flag(sb, success, "success");
            flag(sb, alreadyLogged, "alreadyLogged");
            flag(sb, wrongPassword, "wrongPassword");
            flag(sb, notRegistered, "notRegistered");
            flag(sb, alreadyRegistered, "alreadyRegistered");
            flag(sb, mismatch, "mismatch");
            flag(sb, rule, "rule");
            flag(sb, disabled, "disabled");
            flag(sb, maxAccounts, "maxAccounts");
            flag(sb, wait, "wait");
            flag(sb, email, "emailNeeded");
            flag(sb, usage, "usage");
            flag(sb, weakRegister, "weakRegister");
            flag(sb, weakLogin, "weakLogin");
            return sb.toString().strip();
        }

        private static void flag(StringBuilder sb, boolean on, String name) {
            if (on) sb.append(name).append(' ');
        }
    }

    private static final Pattern CAPTCHA_CODE = Pattern.compile("(?i)(?:^|[\\s\"'(:>«»|*-])/captcha\\s+([A-Za-z0-9]{3,16})(?![A-Za-z0-9_<>%{\\[])");
    private static final String[] PASSWORD = {"password", "heslo", "hesla", "hesl", "passwort"};
    private static final String[] NEGATIVE = {" not ", "n't ", "isnt", "arent", "nejsi", "nie si", "neni ", "nie je", "must ", "musis", "musite", "failed", "unsuccess", "wrong", "first", "nemas", "este nie", "jeste ne", "please log", "please reg", "prosim, prihl", "prosim prihl"};
    private static final String[] SUCCESS = {
        "logged in successfully", "registered successfully", "successfully logged", "successfully registered", "successful login",
        "successful registration", "successfully authenticated", "login successful", "registration successful", "registration complete",
        "you are now logged in", "you have been logged in", "you have logged in", "you are logged in", "you've been logged in",
        "logged in automatically", "automatically logged in", "logged-in due to session", "session reconnection", "auto-logged",
        "welcome back", "you have been registered", "you are now registered", "you have registered", "you've registered",
        "byl jsi prihlasen", "byl jsi uspesne", "bol si prihlasen", "bol si uspesne", "bol si zaregistrovan", "byl jsi zaregistrovan",
        "automaticke prihlas", "automaticke znovuprihlas", "prihlaseni probehlo", "prihlasenie prebehlo", "registrace probehla",
        "registracia prebehla", "registrace uspesna", "registracia uspesna", "prihlaseni uspesne", "prihlasenie uspesne",
        "jsi prihlasen", "jsi zaregistrovan", "si prihlaseny", "si zaregistrovany", "vitej zpet", "vitaj spat"
    };

    private AuthText() {
    }

    static Read read(String plain) {
        String f = fold(plain);
        Read r = new Read(f);
        if (f.isEmpty()) return r;
        commands(f, r);
        r.captchaCode = captchaCode(plain);
        r.usage = has(f, "usage", "pouzij:", "pouziti", "pouzitie", "syntax", "spravne pouzit", "correct use");
        r.twoFactor = has(f, "two-factor", "two factor", "2fa code", "2fa key", "2fa kod", "/2fa", "totp", "authenticator", "dvoufaktor", "dvojfaktor", "dvojfaktorov");
        boolean captcha = has(f, "captcha", "kapcha", "captchu", "captchy");
        boolean bad = has(f, "wrong", "incorrect", "spatn", "nespravn", "zle ", "neplatn") || word(f, "invalid");
        r.captchaOk = captcha && !bad && (has(f, "correct", "solved", "spravn", "v poradku", "uspesn", "vyriesil", "passed") || word(f, "valid"));
        r.verified = !bad && (has(f, "passed the verification", "verified successfully", "successfully verified", "verification successful", "you are verified",
            "you have been verified", "overeni probehlo", "overenie prebehlo", "uspesne overen", "successfully passed", "passed the check", "passed the bot",
            "check passed", "uspesne jsi prosel", "uspesne si presiel", "uspesne si presla", "kontrola probehla", "kontrola prebehla") || has(f, "verif") && has(f, "success", "passed", "uspesn", "complete"));
        r.captchaWrong = captcha && bad;
        boolean mapCode = has(f, "map", "mapy", "mape", "mapu", "mapa") && has(f, "code", "kod", "text", "cislo", "number", "characters", "znaky", "symbol")
            && has(f, "enter", "type", "write", "chat", "zadej", "napis", "opis", "zadaj");
        r.captchaHint = !r.captchaOk && !r.verified && (captcha || mapCode);
        r.maxAccounts = has(f, "maximum number of registrations", "maximum amount of accounts", "too many accounts", "max accounts", "exceeded the maximum",
            "limit pro pocet uctu", "maximum registrovanych", "maximalni pocet uctu", "maximalny pocet uctov", "accounts per ip") || has(f, "prekrocil") && has(f, "uct", "registr", "limit");
        r.email = has(f, "email", "e-mail") && (bad || has(f, "address", "adres", "settings", "nastaven", "not all", "send", "odesl", "posla"));
        r.disabled = has(f, "regist") && has(f, "disabled", "zakazan", "nie je povolen", "neni povolen", "vypnut", "turned off", "not allowed");
        boolean pass = has(f, PASSWORD);
        r.wrongPassword = pass && (bad || has(f, "chybn")) && !captcha && !has(f, "2fa", "verification", "overovac");
        r.mismatch = has(f, "passwords", "hesla ", "hesla!", "hesla.", "hesla,") && has(f, "match", "differ", "neshod", "nezhod", "same", "stejn", "rovnak");
        r.rule = pass && !r.mismatch && has(f, "too short", "too long", "short or", "prilis kratk", "moc kratk", "kratk", "dlouh", "dlhe", "dlhy", "length", "delk", "dlzk",
            "minimal", "maximal", "unsafe", "not safe", "isn't safe", "isnt safe", "nebezpec", "neni bezpec", "nieje bezpec", "nie je bezpec", "illegal", "forbidden",
            "nepovol", "not allowed", "weak", "slab", "choose another", "different one", "zvol si", "name as password", "jmeno jako heslo", "meno ako heslo");
        r.notRegistered = has(f, "isn't registered", "is not registered", "isnt registered", "not registered", "aren't registered", "are not registered",
            "no account", "does not exist", "doesn't exist", "register first", "neni zaregistrovan", "neni registrovan", "nie je zaregistrovan",
            "nie je registrovan", "nejsi zaregistrovan", "nejsi registrovan", "nie si zaregistrovan", "nie si registrovan", "nemas ucet", "nemate ucet",
            "neexistuje");
        r.alreadyRegistered = !r.notRegistered && has(f, "already", "jiz ", "uz ", "occupied", "taken", "obsazen", "zabran", "pouzivan")
            && has(f, "regist", "occupied", "taken", "obsazen", "zabran", "pouzivan") && !has(f, "logged in", "prihlasen", "authorized", "authenticated");
        r.alreadyLogged = has(f, "already logged in", "already authorized", "already authenticated", "jiz jsi prihlasen", "uz jsi prihlasen",
            "uz si prihlasen", "si uz prihlasen", "aktualne si uz prihlas", "jsi jiz prihlasen", "jsi uz prihlasen");
        r.wait = has(f, "too fast", "wait before", "please wait", "pockej", "pockajte", "pomaleji", "pomalsie", "slow down");
        r.success = !r.notRegistered && !r.alreadyRegistered && !r.wrongPassword && success(f);
        boolean quiet = r.result() || r.twoFactor || r.captchaHint || r.captchaOk || r.verified;
        r.weakRegister = !quiet && r.register == null && has(f, "register", "registr");
        r.weakLogin = !quiet && r.login == null && has(f, "log in", "login", "log-in", "prihlas", "authorize first", "autorizuj", "authenticate");
        return r;
    }

    static String captchaCode(String plain) {
        if (plain == null || plain.indexOf('/') < 0) return null;
        Matcher m = CAPTCHA_CODE.matcher(plain);
        while (m.find()) {
            String code = m.group(1);
            String low = code.toLowerCase(Locale.ROOT);
            if (low.equals("code") || low.equals("kod") || low.equals("captcha") || low.equals("text")) continue;
            return code;
        }
        return null;
    }

    private static boolean success(String f) {
        boolean phrase = has(f, SUCCESS);
        if (!phrase) {
            boolean ok = has(f, "successfully", "successful", "uspesn", "uspech") && has(f, "log", "regist", "prihl", "authent", "overen", "autoriz");
            boolean end = endsWith(f, "logged in", "registered", "authenticated", "authorized", "prihlasen", "prihlaseny", "zaregistrovan", "zaregistrovany");
            phrase = ok || end;
        }
        if (!phrase) return false;
        String padded = " " + f + " ";
        for (String n : NEGATIVE) if (padded.contains(n)) return false;
        return true;
    }

    private static boolean endsWith(String f, String... tails) {
        int end = f.length();
        while (end > 0 && "!.?)]* ".indexOf(f.charAt(end - 1)) >= 0) end--;
        String s = f.substring(0, end);
        for (String t : tails) {
            if (!s.endsWith(t)) continue;
            int at = s.length() - t.length();
            if (at == 0 || !Character.isLetterOrDigit(s.charAt(at - 1))) return true;
        }
        return false;
    }

    private static void commands(String f, Read r) {
        int i = 0;
        int n = f.length();
        int found = 0;
        while (i < n && found < 8) {
            int at = f.indexOf('/', i);
            if (at < 0) break;
            i = at + 1;
            if (at > 0) {
                char p = f.charAt(at - 1);
                if (Character.isLetterOrDigit(p) || p == '/' || p == '.' || p == ':' || p == '_' || p == '\\' || p == '<' || p == '%') continue;
            }
            int s = at + 1;
            int e = s;
            while (e < n && e - s < 24 && (isWord(f.charAt(e)))) e++;
            if (e == s) continue;
            if (e < n && f.charAt(e) == '/') continue;
            String label = f.substring(s, e);
            Label kind = label(label);
            if (kind == Label.OTHER) {
                i = e;
                continue;
            }
            found++;
            int passwords = 0;
            boolean email = false, code = false;
            int j = e;
            int args = 0;
            while (j < n && args < 5) {
                while (j < n && f.charAt(j) == ' ') j++;
                if (j >= n) break;
                char c = f.charAt(j);
                String arg;
                boolean optional = false;
                if (c == '<' || c == '{' || c == '[' || c == '(') {
                    char close = c == '<' ? '>' : c == '{' ? '}' : c == '[' ? ']' : ')';
                    int end = f.indexOf(close, j + 1);
                    if (end < 0 || end - j > 40) break;
                    arg = f.substring(j + 1, end).strip();
                    optional = c == '[';
                    if (c == '(' && !placeholder(arg)) break;
                    j = end + 1;
                } else if (isWord(c)) {
                    int w = j;
                    while (w < n && w - j < 24 && isWord(f.charAt(w))) w++;
                    arg = f.substring(j, w);
                    if (!placeholder(arg)) break;
                    j = w;
                } else {
                    break;
                }
                args++;
                if (optional) continue;
                if (has(arg, "mail")) email = true;
                else if (has(arg, "code", "kod", "key", "token", "otp", "2fa", "captcha", "pin")) code = true;
                else passwords++;
            }
            Cmd cmd = new Cmd(kind, label, passwords, email, code);
            switch (kind) {
                case REGISTER -> {
                    if (r.register == null) r.register = cmd;
                }
                case LOGIN -> {
                    if (r.login == null) r.login = cmd;
                }
                case TWO_FACTOR -> r.twoFactor = true;
                default -> {
                }
            }
            i = j;
        }
    }

    static Label label(String label) {
        switch (label) {
            case "register", "reg", "registrar", "registro", "registrovat", "registrace", "registracia", "zaregistrovat", "zaregistruj", "registrieren", "signup", "sign-up" -> {
                return Label.REGISTER;
            }
            case "login", "l", "log", "logon", "logowanie", "prihlasit", "prihlasenie", "prihlaseni", "prihlas", "zaloguj", "entrar", "signin", "sign-in" -> {
                return Label.LOGIN;
            }
            case "captcha", "kapcha" -> {
                return Label.CAPTCHA;
            }
            case "2fa", "totp", "2faconfirm", "authenticator", "otp" -> {
                return Label.TWO_FACTOR;
            }
            case "email", "mail", "setemail", "verifyemail" -> {
                return Label.EMAIL;
            }
            default -> {
                if (label.startsWith("regist")) return Label.REGISTER;
                if (label.startsWith("login")) return Label.LOGIN;
                return Label.OTHER;
            }
        }
    }

    private static boolean placeholder(String arg) {
        return has(arg, "pass", "heslo", "hesla", "hesl", "pw", "pwd", "pswd", "confirm", "repeat", "again", "znovu", "zopakuj", "potvrd",
            "mail", "code", "kod", "key", "token", "otp", "2fa", "captcha", "pin", "secret", "tajn");
    }

    private static boolean isWord(char c) {
        return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '_' || c == '-';
    }

    static boolean has(String s, String... parts) {
        for (String p : parts) if (s.contains(p)) return true;
        return false;
    }

    static boolean word(String s, String w) {
        int from = 0;
        while (true) {
            int at = s.indexOf(w, from);
            if (at < 0) return false;
            int end = at + w.length();
            boolean left = at == 0 || !Character.isLetterOrDigit(s.charAt(at - 1));
            boolean right = end >= s.length() || !Character.isLetterOrDigit(s.charAt(end));
            if (left && right) return true;
            from = at + 1;
        }
    }

    static String fold(String s) {
        if (s == null || s.isEmpty()) return "";
        int len = Math.min(s.length(), CAP);
        StringBuilder pre = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c == '&' && i + 1 < len && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(s.charAt(i + 1)) >= 0) {
                i++;
                continue;
            }
            pre.append(smallCap(c));
        }
        String n = Normalizer.normalize(pre, Normalizer.Form.NFKD);
        StringBuilder sb = new StringBuilder(n.length());
        boolean space = false;
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            int type = Character.getType(c);
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK || type == Character.COMBINING_SPACING_MARK) continue;
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                if (!space && sb.length() > 0) sb.append(' ');
                space = true;
                continue;
            }
            space = false;
            switch (c) {
                case '‘', '’', '‛', 'ʼ', '`', '´' -> sb.append('\'');
                case '“', '”', '„', '«', '»' -> sb.append('"');
                case '‐', '‑', '‒', '–', '—' -> sb.append('-');
                case 'ł' -> sb.append('l');
                case 'Ł' -> sb.append('l');
                default -> sb.append(Character.toLowerCase(c));
            }
        }
        int end = sb.length();
        while (end > 0 && sb.charAt(end - 1) == ' ') end--;
        sb.setLength(end);
        return sb.toString();
    }

    private static char smallCap(char c) {
        return switch (c) {
            case 'ᴀ' -> 'a';
            case 'ʙ' -> 'b';
            case 'ᴄ' -> 'c';
            case 'ᴅ' -> 'd';
            case 'ᴇ' -> 'e';
            case 'ꜰ' -> 'f';
            case 'ɢ' -> 'g';
            case 'ʜ' -> 'h';
            case 'ɪ' -> 'i';
            case 'ᴊ' -> 'j';
            case 'ᴋ' -> 'k';
            case 'ʟ' -> 'l';
            case 'ᴍ' -> 'm';
            case 'ɴ' -> 'n';
            case 'ᴏ' -> 'o';
            case 'ᴘ' -> 'p';
            case 'ǫ' -> 'q';
            case 'ʀ' -> 'r';
            case 'ꜱ' -> 's';
            case 'ᴛ' -> 't';
            case 'ᴜ' -> 'u';
            case 'ᴠ' -> 'v';
            case 'ᴡ' -> 'w';
            case 'ʏ' -> 'y';
            case 'ᴢ' -> 'z';
            case '／' -> '/';
            default -> c;
        };
    }
}
