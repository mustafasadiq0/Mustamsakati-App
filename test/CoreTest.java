import org.mustamsakati.app.core.Core;
import java.util.ArrayList;
import java.util.List;

public class CoreTest {
    static int pass = 0, fail = 0;
    static void check(String name, boolean ok) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(String name, Object a, Object b) { check(name + " [" + a + " vs " + b + "]", a == null ? b == null : a.equals(b)); }

    public static void main(String[] args) {
        // Date math round trip over a wide range
        boolean rt = true;
        for (long e = Core.epochDay(1990, 1, 1); e < Core.epochDay(2100, 12, 31); e += 1) {
            int[] c = Core.civil(e);
            if (Core.epochDay(c[0], c[1], c[2]) != e) { rt = false; break; }
        }
        check("civil roundtrip 1990-2100", rt);
        eq("epoch 1970-01-01", Core.epochDay(1970, 1, 1), 0L);
        eq("epoch 2000-03-01", Core.epochDay(2000, 3, 1), 11017L);
        eq("leap 2028-02-29 valid", Core.parse("2028-02-29") != Long.MIN_VALUE, true);
        eq("2027-02-29 invalid", Core.parse("2027-02-29"), Long.MIN_VALUE);
        eq("2027-02-30 invalid", Core.parse("2027-02-30"), Long.MIN_VALUE);
        eq("garbage invalid", Core.parse("abc"), Long.MIN_VALUE);
        eq("pretty", Core.pretty("2027-03-15"), "15 آذار 2027");
        eq("ymd", Core.ymd(Core.parse("2026-12-13")), "2026-12-13");

        long today = Core.parse("2026-12-13");
        Core.Doc p = new Core.Doc();
        p.type = "passport"; p.reminders = Core.defaultReminders("passport");

        // Far future: nothing due, status OK
        p.expiry = "2028-12-13";
        check("far no due", Core.due(p, today) == null);
        eq("far status", Core.status(p, today), Core.ST_OK);

        // 120 days left: 180 reminder due
        p.expiry = Core.ymd(today + 120);
        Core.Due d = Core.due(p, today);
        eq("120 -> r180", d == null ? null : d.key, "r180");
        Core.markSent(p, d);
        check("after mark none", Core.due(p, today) == null);
        // 25 days later -> 95 left, still nothing; at 90 -> r90
        check("95 left none", Core.due(p, today + 25) == null);
        eq("90 left r90", Core.due(p, today + 30).key, "r90");

        // Newly added doc with 5 days left: only the most urgent (r7) once, and larger windows marked
        Core.Doc v = new Core.Doc();
        v.type = "vehicle"; v.reminders = Core.defaultReminders("vehicle"); v.expiry = Core.ymd(today + 5);
        Core.Due dv = Core.due(v, today);
        eq("5 left -> r7", dv.key, "r7");
        Core.markSent(v, dv);
        check("r30 marked too", v.sent.contains("r30"));
        check("5 left after mark none", Core.due(v, today) == null);
        eq("on expiry r0", Core.due(v, today + 5).key, "r0");
        Core.markSent(v, Core.due(v, today + 5));
        check("2 days after expiry none", Core.due(v, today + 7) == null);
        eq("30 days after expiry x1", Core.due(v, today + 35).key, "x1");
        Core.markSent(v, Core.due(v, today + 35));
        check("40 after none", Core.due(v, today + 45) == null);
        eq("60 after x2", Core.due(v, today + 66).key, "x2");

        // Added already expired 3 days ago: r0 within 7 days
        Core.Doc e = new Core.Doc(); e.expiry = Core.ymd(today - 3);
        eq("expired 3d -> r0", Core.due(e, today).key, "r0");
        eq("expired status", Core.status(e, today), Core.ST_EXPIRED);
        // Expired 20 days, no reminder until 30
        Core.Doc e2 = new Core.Doc(); e2.expiry = Core.ymd(today - 20);
        check("expired 20d none", Core.due(e2, today) == null);
        // No date
        Core.Doc n = new Core.Doc();
        check("no date none", Core.due(n, today) == null);
        eq("no date status", Core.status(n, today), Core.ST_NODATE);

        // Texts
        eq("left 0", Core.leftText(0), "تنتهي اليوم");
        eq("left 1", Core.leftText(1), "تنتهي غداً");
        eq("left 5", Core.leftText(5), "باقي 5 أيام");
        eq("left 45", Core.leftText(45), "باقي 45 يوماً");
        eq("left -3", Core.leftText(-3), "انتهت منذ 3 أيام");
        eq("left 2", Core.leftText(2), "باقي يومان");
        eq("left 400", Core.leftText(400), "باقي سنة وشهر واحد تقريباً");
        eq("left 120", Core.leftText(120), "باقي 4 أشهر تقريباً");
        eq("left 900", Core.leftText(900), "باقي سنتان تقريباً");

        Core.Doc nt = new Core.Doc(); nt.type = "passport"; nt.owner = "أحمد"; nt.expiry = Core.ymd(today + 30);
        eq("notif text", Core.notificationText(Core.due(nt, today)), "جواز السفر (أحمد): تنتهي بعد 30 يوماً، في 12 كانون الثاني 2027.");

        // Sorting
        List<Core.Doc> l = new ArrayList<Core.Doc>();
        Core.Doc a = new Core.Doc(); a.title = "A"; a.expiry = Core.ymd(today + 50);
        Core.Doc b = new Core.Doc(); b.title = "B"; b.expiry = Core.ymd(today - 10);
        Core.Doc c = new Core.Doc(); c.title = "C";
        Core.Doc dd = new Core.Doc(); dd.title = "D"; dd.expiry = Core.ymd(today + 3);
        l.add(a); l.add(b); l.add(c); l.add(dd);
        List<Core.Doc> s = Core.sorted(l, today);
        eq("sort", s.get(0).title + s.get(1).title + s.get(2).title + s.get(3).title, "BDAC");

        eq("mask", Core.maskNumber("A12345678"), "•••••5678");
        System.out.println("core tests pass=" + pass + " fail=" + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
