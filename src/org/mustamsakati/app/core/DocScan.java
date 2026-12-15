package org.mustamsakati.app.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts expiry date (and, when reliable, document type, number and issue date) from OCR text of a document photo.
 * 1) Machine-readable zone (passports TD3, ID cards TD1, TD2) validated by ICAO 9303 check digits.
 * 2) Otherwise, printed dates near expiry/issue keywords in Arabic or English.
 * The user always confirms the result.
 */
public final class DocScan {
    private DocScan() {}

    public static final int SRC_NONE = 0, SRC_MRZ = 1, SRC_KEYWORD = 2, SRC_GUESS = 3;

    public static final class Result {
        public String expiry = "", issue = "", number = "", type = "", birth = "";
        public int source = SRC_NONE;
        public boolean checked;       // MRZ check digits passed
        public final List<String> otherDates = new ArrayList<String>();

        public boolean found() { return !expiry.isEmpty(); }

        public String sourceText() {
            switch (source) {
                case SRC_MRZ: return checked ? "من الشريط المقروء آلياً (MRZ) مع أرقام التحقق: قراءة موثوقة"
                        : "من الشريط المقروء آلياً (MRZ) دون تطابق أرقام التحقق: راجعه";
                case SRC_KEYWORD: return "من التاريخ المكتوب بجانب «تاريخ الانتهاء»: راجعه";
                case SRC_GUESS: return "أبعد تاريخ في الصورة، وقد لا يكون تاريخ الانتهاء: راجعه جيداً";
                default: return "";
            }
        }
    }

    // ------------------------------------------------------------------ MRZ

    static int charValue(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'A' && c <= 'Z') return c - 'A' + 10;
        return 0; // '<'
    }

    public static int checkDigit(String s) {
        int[] w = {7, 3, 1};
        int sum = 0;
        for (int i = 0; i < s.length(); i++) sum += charValue(s.charAt(i)) * w[i % 3];
        return sum % 10;
    }

    static boolean checkOk(String field, char check) {
        if (check == '<') return field.replace("<", "").isEmpty();
        return check >= '0' && check <= '9' && checkDigit(field) == check - '0';
    }

    /** Normalizes an OCR'd MRZ line: uppercase, common confusions for '<', drop spaces. */
    static String cleanMrz(String line) {
        String s = line.toUpperCase(Locale.ROOT)
                .replace('«', '<').replace('»', '<').replace('>', '<').replace('›', '<').replace('‹', '<').replace('〈', '<').replace('(', '<').replace('[', '<').replace('{', '<')
                .replace(" ", "").replace("\t", "");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '<') b.append(c);
        }
        // Runs like "KKK" or "<K<" inside filler areas are misread '<'
        return b.toString().replaceAll("(?<=<)[KXL](?=<)", "<").replaceAll("<[KXL]{1,2}<", "<<<");
    }

    /** Digit-field repair: OCR letter/digit confusions. */
    static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case 'O': case 'Q': case 'D': b.append('0'); break;
                case 'I': case 'L': b.append('1'); break;
                case 'Z': b.append('2'); break;
                case 'S': b.append('5'); break;
                case 'G': b.append('6'); break;
                case 'B': b.append('8'); break;
                case 'T': b.append('7'); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    /** YYMMDD to yyyy-MM-dd. Expiry: 20YY. Birth: pivot on current year. */
    static String mrzDate(String yymmdd, boolean expiry, int currentYear) {
        if (!yymmdd.matches("\\d{6}")) return "";
        int yy = Integer.parseInt(yymmdd.substring(0, 2)), mm = Integer.parseInt(yymmdd.substring(2, 4)), dd = Integer.parseInt(yymmdd.substring(4, 6));
        int y;
        if (expiry) y = 2000 + yy;
        else y = (2000 + yy > currentYear) ? 1900 + yy : 2000 + yy;
        String r = Core.ymd(y, mm, dd);
        return Core.parse(r) == Long.MIN_VALUE ? "" : r;
    }

    private static final String DG = "[0-9OQDILZSGBT]";
    /** birth(6) check sex expiry(6) check: shared by TD1, TD2 and TD3 second lines. */
    private static final Pattern CORE = Pattern.compile("(" + DG + "{6})(" + DG + "|<)([A-Z0-9<])(" + DG + "{6})(" + DG + "|<)");

    static Result tryMrz(String text, int currentYear) {
        List<String> lines = new ArrayList<String>();
        for (String raw : text.split("\\r?\\n")) {
            String c = cleanMrz(raw);
            if (c.length() >= 20) lines.add(c);
        }
        Result best = null;
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            Matcher m = CORE.matcher(l);
            int from = 0;
            while (from < l.length() && m.find(from)) {
                from = m.start() + 1;
                String birth = digits(m.group(1)), exp = digits(m.group(4));
                char bC = digits(m.group(2)).charAt(0), eC = digits(m.group(5)).charAt(0);
                char sex = m.group(3).charAt(0);
                boolean sexOk = sex == 'M' || sex == 'F' || sex == 'X' || sex == '<';
                boolean bOk = checkOk(birth, bC), eOk = checkOk(exp, eC);
                String e = mrzDate(exp, true, currentYear);
                if (e.isEmpty() || Core.parse(mrzDate(birth, false, currentYear)) == Long.MIN_VALUE) continue;
                boolean checked = bOk && eOk;
                if (!checked && !(sexOk && l.contains("<<"))) continue; // unchecked match must at least look like MRZ
                Result r = new Result();
                r.source = SRC_MRZ;
                r.expiry = e;
                r.birth = mrzDate(birth, false, currentYear);
                r.checked = checked;
                // TD3: document number sits 13 chars before birth; TD1: on the previous line at 5..14
                int st = m.start();
                if (st >= 13) {
                    String num = l.substring(st - 13, st - 4);
                    char nC = digits(l.substring(st - 4, st - 3)).charAt(0);
                    if (checkOk(num, nC)) r.number = num.replace("<", "");
                    else if (checkOk(digits(num), nC)) r.number = digits(num).replace("<", "");
                } else if (i > 0 && lines.get(i - 1).length() >= 15) {
                    String a = lines.get(i - 1);
                    int k = a.indexOf("IRQ");
                    int ns = k >= 0 && k <= 4 ? k + 3 : 5;
                    if (a.length() >= ns + 10) {
                        String num = a.substring(ns, ns + 9);
                        if (checkOk(num, digits(a.substring(ns + 9, ns + 10)).charAt(0))) r.number = num.replace("<", "");
                    }
                }
                if (best == null || (r.checked && !best.checked)) best = r;
                if (best.checked) break;
            }
            if (best != null && best.checked) break;
        }
        if (best != null) {
            for (String l : lines) {
                if (l.startsWith("P<") || l.startsWith("PA") || l.startsWith("PO")) best.type = "passport";
                else if (l.matches("^(I|A|C)[A-Z<][A-Z<]{3}[A-Z0-9<]{10}.*")) { if (best.type.isEmpty()) best.type = "national_id"; }
                else if (l.startsWith("V<") || l.startsWith("VI")) best.type = "visa";
            }
        }
        return best;
    }

    /** Passport/TD2 second line: num(9) c nat(3) birth(6) c sex expiry(6) c ... Scans every alignment (OCR may add or drop chars at the ends). */
    static Result parseTd3Line2(String l, int cy) {
        if (l.length() < 28) return null;
        Result best = null;
        for (int off = 0; off + 28 <= l.length(); off++) {
            String s = l.substring(off);
            String nat = s.substring(10, 13);
            if (!nat.matches("[A-Z<]{3}")) continue;
            String num = s.substring(0, 9);
            char numC = digits(s.substring(9, 10)).charAt(0);
            String birth = digits(s.substring(13, 19));
            char birthC = digits(s.substring(19, 20)).charAt(0);
            char sex = s.charAt(20);
            String exp = digits(s.substring(21, 27));
            char expC = digits(s.substring(27, 28)).charAt(0);
            if (!(sex == 'M' || sex == 'F' || sex == '<' || sex == 'X')) continue;
            if (!exp.matches("\\d{6}") || !birth.matches("\\d{6}")) continue;
            Result r = build(num, numC, birth, birthC, exp, expC, cy);
            if (r == null) continue;
            if (r.checked) return r;
            if (best == null) best = r;
        }
        return best;
    }

    /** TD2 second line (36 chars): same layout as TD3 up to expiry. */
    static Result parseTd2Line2(String l, int cy) {
        return null; // covered by the alignment scan in parseTd3Line2
    }

    private static String padTo44(String s) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < 44) b.append('<');
        return b.toString();
    }

    /** ID card TD1: line1 = type(2) issuer(3) num(9) c ...; line2 = birth(6) c sex expiry(6) c ... */
    static Result parseTd1(String l1, String l2, int cy) {
        if (l1.length() < 28 || l2.length() < 28) return null;
        String a = l1.length() > 30 ? l1.substring(0, 30) : l1;
        String b = l2.length() > 30 ? l2.substring(0, 30) : l2;
        if (!(a.charAt(0) == 'I' || a.charAt(0) == 'A' || a.charAt(0) == 'C')) return null;
        String num = a.substring(5, 14);
        char numC = digits(a.substring(14, 15)).charAt(0);
        Result r = td1Line2(b, cy);
        if (r == null) return null;
        r.number = num.replace("<", "");
        boolean numOk = checkOk(num, numC);
        r.checked = r.checked && numOk;
        return r;
    }

    static Result parseTd1Line2Only(String l, int cy) {
        if (l.length() < 28 || l.length() > 32) return null;
        return td1Line2(l, cy);
    }

    static Result td1Line2(String b, int cy) {
        String birth = digits(b.substring(0, 6));
        char birthC = digits(b.substring(6, 7)).charAt(0);
        char sex = b.charAt(7);
        String exp = digits(b.substring(8, 14));
        char expC = digits(b.substring(14, 15)).charAt(0);
        if (!(sex == 'M' || sex == 'F' || sex == '<' || sex == 'X')) return null;
        if (!exp.matches("\\d{6}") || !birth.matches("\\d{6}")) return null;
        String e = mrzDate(exp, true, cy);
        if (e.isEmpty()) return null;
        Result r = new Result();
        r.source = SRC_MRZ;
        r.expiry = e;
        r.birth = mrzDate(birth, false, cy);
        r.checked = checkOk(exp, expC) && checkOk(birth, birthC);
        return r;
    }

    private static Result build(String num, char numC, String birth, char birthC, String exp, char expC, int cy) {
        String e = mrzDate(exp, true, cy);
        if (e.isEmpty()) return null;
        Result r = new Result();
        r.source = SRC_MRZ;
        r.expiry = e;
        r.birth = mrzDate(birth, false, cy);
        r.number = num.replace("<", "");
        r.checked = checkOk(exp, expC) && (birth.matches("\\d{6}") ? checkOk(birth, birthC) : true);
        if (!checkOk(num, numC)) {
            // Try digit repair on the number only for display
            if (checkOk(digits(num), numC)) r.number = digits(num).replace("<", "");
        }
        return r;
    }

    // ------------------------------------------------------------------ printed dates

    private static final String[] EN_MONTHS = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
    private static final String[][] AR_MONTHS = {
            {"كانون الثاني", "يناير"}, {"شباط", "فبراير"}, {"اذار", "مارس"}, {"نيسان", "ابريل"}, {"ايار", "مايو"}, {"حزيران", "يونيو"},
            {"تموز", "يوليو"}, {"اب", "اغسطس"}, {"ايلول", "سبتمبر"}, {"تشرين الاول", "اكتوبر"}, {"تشرين الثاني", "نوفمبر"}, {"كانون الاول", "ديسمبر"}};

    private static final Pattern D_DMY = Pattern.compile("(?<!\\d)(\\d{1,2})\\s?[/\\-.\\\\]\\s?(\\d{1,2})\\s?[/\\-.\\\\]\\s?(\\d{4})(?!\\d)");
    private static final Pattern D_YMD = Pattern.compile("(?<!\\d)(\\d{4})\\s?[/\\-.\\\\]\\s?(\\d{1,2})\\s?[/\\-.\\\\]\\s?(\\d{1,2})(?!\\d)");
    private static final Pattern D_MON = Pattern.compile("(?<!\\d)(\\d{1,2})\\s?[ ./-]?\\s?(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*\\.?\\s?[ ./-]?\\s?(\\d{4}|\\d{2})(?!\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern D_MMYY = Pattern.compile("(?<!\\d)(0[1-9]|1[0-2])\\s?/\\s?(\\d{2})(?![\\d/])");
    private static final Pattern K_EXP = Pattern.compile("انتهاء|الانتهاء|النفاذ|نفاذ|صالحه لغايه|صالح لغايه|صالحه حتي|صالح حتي|لغايه|ينتهي|تنتهي|الصلاحيه|expiry|expiration|expires|exp\\.?(?![a-z])|valid until|valid thru|valid to|good thru|date of expiry|until", Pattern.CASE_INSENSITIVE);
    private static final Pattern K_ISS = Pattern.compile("اصدار|الاصدار|الإصدار|تاريخ المنح|date of issue|issued|issue date|issue", Pattern.CASE_INSENSITIVE);
    private static final Pattern K_BIRTH = Pattern.compile("الولاده|ولاده|المواليد|مواليد|birth|dob|تولد", Pattern.CASE_INSENSITIVE);

    static final class Hit { int start, end; String ymd; long day; }

    static String fold(String s) {
        // Arabic-Indic digits, letter variants, and lowercase for keyword matching
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c >= '٠' && c <= '٩') b.append((char) ('0' + (c - '٠')));
            else if (c >= '۰' && c <= '۹') b.append((char) ('0' + (c - '۰')));
            else if (c == 'أ' || c == 'إ' || c == 'آ') b.append('ا');
            else if (c == 'ة') b.append('ه');
            else if (c == 'ى') b.append('ي');
            else if ((c >= 'ً' && c <= 'ْ') || c == 'ـ' || (c >= '​' && c <= '‏')) continue;
            else b.append(c);
        }
        return b.toString();
    }

    static List<Hit> dates(String t) {
        List<Hit> out = new ArrayList<Hit>();
        Matcher m = D_YMD.matcher(t);
        while (m.find()) add(out, m, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        m = D_DMY.matcher(t);
        while (m.find()) {
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2)), y = Integer.parseInt(m.group(3));
            // Iraq and most Arab countries write day/month/year; if the first part can't be a day-month pair, swap.
            if (b > 12 && a <= 12) add(out, m, y, a, b); else add(out, m, y, b, a);
        }
        m = D_MON.matcher(t);
        while (m.find()) {
            int mon = 0;
            String mm = m.group(2).toUpperCase(Locale.ROOT);
            for (int i = 0; i < 12; i++) if (EN_MONTHS[i].equals(mm)) mon = i + 1;
            int y = Integer.parseInt(m.group(3));
            if (y < 100) y += 2000;
            add(out, m, y, mon, Integer.parseInt(m.group(1)));
        }
        for (int i = 0; i < 12; i++) {
            for (String name : AR_MONTHS[i]) {
                Matcher am = Pattern.compile("(?<!\\d)(\\d{1,2})\\s?(?:من\\s)?" + name + "\\s?(\\d{4})(?!\\d)").matcher(t);
                while (am.find()) add(out, am, Integer.parseInt(am.group(2)), i + 1, Integer.parseInt(am.group(1)));
            }
        }
        // remove overlapping duplicates
        List<Hit> res = new ArrayList<Hit>();
        for (Hit h : out) {
            boolean dup = false;
            for (Hit r : res) if (h.start < r.end && r.start < h.end) dup = true;
            if (!dup) res.add(h);
        }
        return res;
    }

    private static void add(List<Hit> out, Matcher m, int y, int mo, int d) {
        if (y < 1900 || y > 2100) return;
        String s = Core.ymd(y, mo, d);
        long e = Core.parse(s);
        if (e == Long.MIN_VALUE) return;
        Hit h = new Hit();
        h.start = m.start(); h.end = m.end(); h.ymd = s; h.day = e;
        out.add(h);
    }

    /** Is a keyword within `window` chars before (or right after) the date? */
    private static boolean near(Pattern k, String t, Hit h, int before, int after) {
        int a = Math.max(0, h.start - before);
        String pre = t.substring(a, h.start);
        String post = t.substring(h.end, Math.min(t.length(), h.end + after));
        Matcher mp = k.matcher(pre);
        boolean hitPre = false;
        while (mp.find()) hitPre = true;
        return hitPre || k.matcher(post).find();
    }

    // ------------------------------------------------------------------ public

    public static Result scan(String ocrText, long today) {
        int cy = Core.civil(today)[0];
        String raw = ocrText == null ? "" : ocrText;
        Result r = tryMrz(raw, cy);
        String t = fold(raw);
        String tl = t.toLowerCase(Locale.ROOT);
        if (r == null) r = new Result();
        String guessType = guessType(tl);
        if (r.type.isEmpty()) r.type = guessType;

        List<Hit> hits = dates(t);
        for (Hit h : hits) r.otherDates.add(h.ymd);
        // Issue date (keyword) even when MRZ found
        for (Hit h : hits) if (near(K_ISS, tl, h, 35, 0) && !near(K_EXP, tl, h, 18, 0) && !near(K_BIRTH, tl, h, 25, 0)) { r.issue = h.ymd; break; }
        if (r.found() && r.checked) return r;

        // Keyword-anchored expiry
        Hit kw = null;
        for (Hit h : hits) if (near(K_EXP, tl, h, 40, 0) && !near(K_BIRTH, tl, h, 20, 0)) { if (kw == null || h.day > kw.day) kw = h; }
        if (kw == null) for (Hit h : hits) if (near(K_EXP, tl, h, 0, 25)) { kw = h; break; }
        if (kw != null) {
            if (!r.found() || Math.abs(Core.parse(r.expiry) - kw.day) > 0) {
                if (!r.found()) { r.expiry = kw.ymd; r.source = SRC_KEYWORD; }
            }
            return r;
        }
        if (r.found()) return r; // unchecked MRZ is still better than a guess

        // Bank-card style MM/YY next to VALID THRU / EXP
        Matcher mm = D_MMYY.matcher(t);
        while (mm.find()) {
            String pre = tl.substring(Math.max(0, mm.start() - 25), mm.start());
            if (K_EXP.matcher(pre).find()) {
                int mo = Integer.parseInt(mm.group(1)), y = 2000 + Integer.parseInt(mm.group(2));
                long first = Core.epochDay(y, mo, 1);
                long last = (mo == 12 ? Core.epochDay(y + 1, 1, 1) : Core.epochDay(y, mo + 1, 1)) - 1;
                if (first > 0) { r.expiry = Core.ymd(last); r.source = SRC_KEYWORD; if (r.type.isEmpty()) r.type = "bank_card"; return r; }
            }
        }
        // Fallback guess: latest date that's in the future (expiry is usually the latest date printed)
        Hit latest = null;
        for (Hit h : hits) if (h.day >= today - 366 && !near(K_BIRTH, tl, h, 25, 0) && (latest == null || h.day > latest.day)) latest = h;
        if (latest != null && hits.size() >= 1) {
            r.expiry = latest.ymd;
            r.source = SRC_GUESS;
        }
        return r;
    }

    static String guessType(String text) {
        String tl = text.replace(" ", "");
        if (tl.matches("(?s).*(جواز|passport|p<irq|p<).*")) return "passport";
        if (tl.matches("(?s).*(البطاقهالوطنيه|البطاقةالوطنية|الهويهالوطنيه|nationalid|nationalcard|idirq|i<irq|republicofiraqministryofinterior).*")) return "national_id";
        if (tl.matches("(?s).*(اجازهالسوق|اجازةالسوق|اجازهسوق|رخصهالقياده|رخصةالقيادة|driving|driver|licen[cs]e).*")) return "driving";
        if (tl.matches("(?s).*(سنويه|سنوية|تسجيلالمركبه|تسجيلالمركبة|اجازهتسجيل|vehicleregistration|registrationcertificate).*")) return "vehicle";
        if (tl.matches("(?s).*(بطاقهالسكن|بطاقةالسكن|residencecard).*")) return "residence";
        if (tl.matches("(?s).*(validthru|goodthru|mastercard|visadebit|debit|creditcard).*")) return "bank_card";
        if (tl.matches("(?s).*(visa|فيزا|تاشيره|تأشيرة|اقامه|إقامة|residencepermit).*")) return "visa";
        if (tl.matches("(?s).*(insurance|تامين|تأمين|بوليصه).*")) return "insurance";
        return "";
    }
}
