package org.mustamsakati.app.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Pure-Java core for Mustamsakati: document model, types, date math and reminder logic. No Android deps. */
public final class Core {
    private Core() {}

    // ------------------------------------------------------------------ document types

    public static final class Type {
        public final String id, name, icon, hint;
        public final int[] reminders;

        Type(String id, String icon, String name, int[] reminders, String hint) {
            this.id = id; this.icon = icon; this.name = name; this.reminders = reminders; this.hint = hint;
        }
    }

    public static final Type[] TYPES = {
        new Type("national_id", "🪪", "البطاقة الوطنية", new int[]{90, 30, 7, 0}, null),
        new Type("passport", "🛂", "جواز السفر", new int[]{180, 90, 30, 7, 0},
                "كثير من الدول تشترط أن يكون الجواز صالحاً 6 أشهر على الأقل عند السفر، لذلك نذكّرك قبل 6 أشهر."),
        new Type("driving", "🚗", "إجازة السوق", new int[]{60, 30, 7, 0}, null),
        new Type("vehicle", "🚙", "سنوية السيارة", new int[]{30, 7, 0}, null),
        new Type("residence", "🏠", "بطاقة السكن", new int[]{60, 30, 7, 0}, null),
        new Type("visa", "✈️", "فيزا / إقامة", new int[]{60, 30, 14, 7, 0}, null),
        new Type("insurance", "🛡️", "تأمين", new int[]{30, 7, 0}, null),
        new Type("bank_card", "💳", "بطاقة مصرفية", new int[]{30, 7, 0}, null),
        new Type("work_id", "🏢", "هوية العمل", new int[]{30, 7, 0}, null),
        new Type("health", "🩺", "شهادة أو بطاقة صحية", new int[]{30, 7, 0}, null),
        new Type("subscription", "🔁", "اشتراك أو تجديد دوري", new int[]{7, 1, 0}, null),
        new Type("other", "📄", "وثيقة أخرى", new int[]{30, 7, 0}, null),
    };

    public static final int[] REMINDER_CHOICES = {180, 90, 60, 30, 14, 7, 3, 1, 0};

    public static Type type(String id) {
        for (Type t : TYPES) if (t.id.equals(id)) return t;
        return TYPES[TYPES.length - 1];
    }

    public static String reminderLabel(int d) {
        if (d == 0) return "يوم الانتهاء";
        if (d == 1) return "قبل يوم";
        if (d == 7) return "قبل أسبوع";
        if (d == 14) return "قبل أسبوعين";
        if (d == 30) return "قبل شهر";
        if (d == 60) return "قبل شهرين";
        if (d == 90) return "قبل 3 أشهر";
        if (d == 180) return "قبل 6 أشهر";
        return "قبل " + d + " أيام";
    }

    // ------------------------------------------------------------------ model

    public static final class Doc {
        public long id;
        public String type = "other", title = "", owner = "أنا", number = "", issue = "", expiry = "", notes = "";
        public int[] reminders = {30, 7, 0};
        /** Reminder keys already notified: "r30", "r7", "r0", "x1" (1 month after expiry)... */
        public final Set<String> sent = new LinkedHashSet<String>();
        public long created, updated;

        public String displayTitle() {
            return title == null || title.trim().isEmpty() ? type(type).name : title.trim();
        }
    }

    // ------------------------------------------------------------------ date math (proleptic Gregorian, epoch days)

    /** Days from 1970-01-01 (Howard Hinnant's days_from_civil). */
    public static long epochDay(int y, int m, int d) {
        y -= m <= 2 ? 1 : 0;
        long era = (y >= 0 ? y : y - 399) / 400;
        long yoe = y - era * 400;
        long doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    /** {y, m, d} from epoch day. */
    public static int[] civil(long z) {
        z += 719468;
        long era = (z >= 0 ? z : z - 146096) / 146097;
        long doe = z - era * 146097;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        long d = doy - (153 * mp + 2) / 5 + 1;
        long m = mp + (mp < 10 ? 3 : -9);
        return new int[]{(int) (y + (m <= 2 ? 1 : 0)), (int) m, (int) d};
    }

    /** Parses yyyy-MM-dd; returns Long.MIN_VALUE if invalid. */
    public static long parse(String ymd) {
        if (ymd == null) return Long.MIN_VALUE;
        String[] p = ymd.trim().split("-");
        if (p.length != 3) return Long.MIN_VALUE;
        try {
            int y = Integer.parseInt(p[0]), m = Integer.parseInt(p[1]), d = Integer.parseInt(p[2]);
            if (y < 1900 || y > 2200 || m < 1 || m > 12 || d < 1 || d > 31) return Long.MIN_VALUE;
            long e = epochDay(y, m, d);
            int[] back = civil(e);
            if (back[0] != y || back[1] != m || back[2] != d) return Long.MIN_VALUE; // e.g. 2027-02-30
            return e;
        } catch (NumberFormatException ex) {
            return Long.MIN_VALUE;
        }
    }

    public static String ymd(int y, int m, int d) {
        return String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m, d);
    }

    public static String ymd(long epochDay) {
        int[] c = civil(epochDay);
        return ymd(c[0], c[1], c[2]);
    }

    /** Iraqi/Levantine month names. */
    public static final String[] MONTHS = {"كانون الثاني", "شباط", "آذار", "نيسان", "أيار", "حزيران",
            "تموز", "آب", "أيلول", "تشرين الأول", "تشرين الثاني", "كانون الأول"};

    public static String pretty(String ymd) {
        long e = parse(ymd);
        if (e == Long.MIN_VALUE) return "—";
        int[] c = civil(e);
        return c[2] + " " + MONTHS[c[1] - 1] + " " + c[0];
    }

    public static String monthTitle(int y, int m) { return MONTHS[m - 1] + " " + y; }

    /** Days until expiry (negative = expired). Integer.MIN_VALUE if no valid date. */
    public static int daysLeft(Doc d, long today) {
        long e = parse(d.expiry);
        if (e == Long.MIN_VALUE) return Integer.MIN_VALUE;
        return (int) (e - today);
    }

    public static final int ST_EXPIRED = 0, ST_SOON = 1, ST_OK = 2, ST_NODATE = 3;

    /** Soon = within the document's earliest reminder window (at least 30 days). */
    public static int status(Doc d, long today) {
        int left = daysLeft(d, today);
        if (left == Integer.MIN_VALUE) return ST_NODATE;
        if (left < 0) return ST_EXPIRED;
        int win = 30;
        for (int r : d.reminders) win = Math.max(win, Math.min(r, 90));
        return left <= win ? ST_SOON : ST_OK;
    }

    public static String leftText(int left) {
        if (left == Integer.MIN_VALUE) return "بلا تاريخ";
        if (left == 0) return "تنتهي اليوم";
        if (left == 1) return "تنتهي غداً";
        if (left == -1) return "انتهت أمس";
        if (left < 0) return "انتهت منذ " + count(-left);
        if (left > 60) {
            int months = Math.round(left / 30.44f);
            if (months >= 24) { int y = months / 12; return "باقي " + (y == 2 ? "سنتان" : y + (y <= 10 ? " سنوات" : " سنة")) + " تقريباً"; }
            if (months >= 12) return "باقي سنة" + (months > 12 ? " و" + plural(months - 12, "شهر", "شهران", "أشهر", "شهراً") : "") + " تقريباً";
            return "باقي " + plural(months, "شهر", "شهران", "أشهر", "شهراً") + " تقريباً";
        }
        return "باقي " + count(left);
    }

    static String count(int days) { return plural(days, "يوم", "يومان", "أيام", "يوماً"); }

    /** Arabic number agreement: 1, 2, 3-10 (plural), 11+ (accusative singular). */
    static String plural(int n, String one, String two, String few, String many) {
        if (n == 1) return one + " واحد";
        if (n == 2) return two;
        if (n >= 3 && n <= 10) return n + " " + few;
        return n + " " + many;
    }

    // ------------------------------------------------------------------ reminders

    public static final class Due {
        public final Doc doc;
        public final int left;
        public final String key;

        Due(Doc d, int left, String key) { this.doc = d; this.left = left; this.key = key; }
    }

    /**
     * Returns the single most relevant unsent reminder for this document today, or null.
     * Reminder r fires when left <= r. After expiry, one reminder per 30 days (up to 12).
     */
    public static Due due(Doc d, long today) {
        int left = daysLeft(d, today);
        if (left == Integer.MIN_VALUE) return null;
        if (left < 0) {
            int k = Math.min(12, (-left) / 30);
            if (k == 0) {
                // Just expired: the "on expiry" reminder covers it if not sent yet
                boolean wants0 = false;
                for (int r : d.reminders) if (r == 0) wants0 = true;
                if (wants0 && !d.sent.contains("r0") && -left <= 7) return new Due(d, left, "r0");
                return null;
            }
            String key = "x" + k;
            return d.sent.contains(key) ? null : new Due(d, left, key);
        }
        int best = Integer.MAX_VALUE;
        for (int r : d.reminders) if (left <= r && r < best && !d.sent.contains("r" + r)) best = r;
        if (best == Integer.MAX_VALUE) return null;
        return new Due(d, left, "r" + best);
    }

    /** Marks a reminder as sent; also marks all larger (already passed) reminder windows. */
    public static void markSent(Doc d, Due due) {
        d.sent.add(due.key);
        if (due.key.startsWith("r")) {
            int r = Integer.parseInt(due.key.substring(1));
            for (int x : d.reminders) if (x >= r) d.sent.add("r" + x);
        } else {
            for (int x : d.reminders) d.sent.add("r" + x);
        }
    }

    public static List<Due> dueAll(List<Doc> docs, long today) {
        List<Due> out = new ArrayList<Due>();
        for (Doc d : docs) {
            Due x = due(d, today);
            if (x != null) out.add(x);
        }
        return out;
    }

    public static String notificationText(Due u) {
        Doc d = u.doc;
        String who = d.owner == null || d.owner.trim().isEmpty() || d.owner.trim().equals("أنا") ? "" : " (" + d.owner.trim() + ")";
        String when;
        if (u.left < 0) when = "انتهت منذ " + count(-u.left) + ". لا تنسَ تجديدها.";
        else if (u.left == 0) when = "تنتهي اليوم.";
        else when = "تنتهي " + (u.left == 1 ? "غداً" : "بعد " + count(u.left)) + "، في " + pretty(d.expiry) + ".";
        return d.displayTitle() + who + ": " + when;
    }

    /** Sorted copy: expired first (most overdue first), then by soonest expiry, no-date last. */
    public static List<Doc> sorted(List<Doc> docs, final long today) {
        List<Doc> l = new ArrayList<Doc>(docs);
        Collections.sort(l, new Comparator<Doc>() {
            public int compare(Doc a, Doc b) {
                int la = daysLeft(a, today), lb = daysLeft(b, today);
                if (la == Integer.MIN_VALUE && lb == Integer.MIN_VALUE) return a.displayTitle().compareTo(b.displayTitle());
                if (la == Integer.MIN_VALUE) return 1;
                if (lb == Integer.MIN_VALUE) return -1;
                return Integer.compare(la, lb);
            }
        });
        return l;
    }

    public static int[] defaultReminders(String typeId) {
        int[] r = type(typeId).reminders;
        return Arrays.copyOf(r, r.length);
    }

    /** Masks a document number for display: keeps last 4 characters. */
    public static String maskNumber(String n) {
        if (n == null) return "";
        String t = n.trim();
        if (t.length() <= 4) return t;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length() - 4; i++) b.append('•');
        return b + t.substring(t.length() - 4);
    }
}
