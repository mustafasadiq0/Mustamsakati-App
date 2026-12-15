package org.mustamsakati.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import android.widget.CompoundButton;

import org.json.JSONObject;
import org.mustamsakati.app.core.Core;
import org.mustamsakati.app.core.DocScan;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    static final String REPO = "https://github.com/mustafasadiq0/Mustamsakati-App";
    static final String UR = "https://ur.gov.iq";
    static final int REQ_CAMERA = 51, REQ_GALLERY = 52, REQ_EXPORT = 53, REQ_IMPORT = 54, REQ_NOTIF = 55;

    abstract static class Act implements View.OnClickListener, Runnable {
        public void onClick(View v) { run(); }
    }

    static final class Pal {
        int bg, card, text, sub, primary, onPrimary, red, redBg, amber, amberBg, green, greenBg, border, chip;
        boolean dark;
    }

    Store store;
    Pal c;
    float scale = 1f;
    LinearLayout root, body, nav;
    ScrollView scroll;
    TextView hTitle, hSub, hBack;
    int tab = 0;
    final ArrayList<Runnable> stack = new ArrayList<Runnable>();
    Runnable current;
    String ownerFilter = null;

    // edit state
    Core.Doc edit;
    boolean editIsNew;
    LinearLayout scanBox;
    OcrHelper ocr;
    TextView expiryBtn, issueBtn;
    EditText titleEdit, ownerEdit, numberEdit, notesEdit;

    Object backCb;
    boolean backRegistered;

    // ================================================================ lifecycle

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        store = new Store(this);
        c = palette();
        int ts = store.getInt(Store.K_TEXT, 0);
        scale = ts == 2 ? 1.3f : (ts == 1 ? 1.15f : 1f);
        if (store.getBool(Store.K_SECURE, false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        buildShell();
        Reminders.schedule(this);
        if (saved != null) tab = saved.getInt("tab", 0);
        showTab(tab);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }

    void handleIntent(Intent i) {
        if (i == null) return;
        final long id = i.getLongExtra("doc", 0);
        i.removeExtra("doc");
        if (id != 0 && store.find(id) != null) {
            showTab(0);
            open(new Act() { public void run() { screenDetail(id); } });
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putInt("tab", tab); }

    @Override
    protected void onResume() {
        super.onResume();
        if (current != null && stack.isEmpty() && (tab == 0 || tab == 1)) current.run(); // refresh "days left" after midnight
    }

    @Override
    protected void onDestroy() {
        if (ocr != null) ocr.destroy();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() { if (!goBack()) super.onBackPressed(); }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (req == REQ_CAMERA) startScan(PhotoProvider.URI);
        else if (req == REQ_GALLERY && data != null && data.getData() != null) startScan(data.getData());
        else if (req == REQ_EXPORT && data != null && data.getData() != null) doExport(data.getData());
        else if (req == REQ_IMPORT && data != null && data.getData() != null) doImport(data.getData());
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        if (req == REQ_NOTIF && current != null && stack.isEmpty()) current.run();
    }

    // ================================================================ theme & shell

    Pal palette() {
        Pal p = new Pal();
        int mode = store.getInt(Store.K_THEME, 0);
        boolean sysDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        p.dark = mode == 2 || (mode == 0 && sysDark);
        if (!p.dark) {
            p.bg = 0xFFF2F6F5; p.card = 0xFFFFFFFF; p.text = 0xFF15201E; p.sub = 0xFF5A6865; p.primary = 0xFF0E7C66; p.onPrimary = 0xFFFFFFFF;
            p.red = 0xFFC62828; p.redBg = 0xFFFDECEC; p.amber = 0xFF9A5B00; p.amberBg = 0xFFFFF3DC; p.green = 0xFF2E7D32; p.greenBg = 0xFFE8F5E9;
            p.border = 0xFFDAE4E1; p.chip = 0xFFE7F2EF;
        } else {
            p.bg = 0xFF0D1513; p.card = 0xFF17211F; p.text = 0xFFE6EEEC; p.sub = 0xFF98A8A4; p.primary = 0xFF4FC3A1; p.onPrimary = 0xFF04140F;
            p.red = 0xFFFF6B6B; p.redBg = 0xFF3A1D20; p.amber = 0xFFFFB74D; p.amberBg = 0xFF3A2C14; p.green = 0xFF66BB6A; p.greenBg = 0xFF173022;
            p.border = 0xFF283633; p.chip = 0xFF1D2B28;
        }
        return p;
    }

    void buildShell() {
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(c.bg));
        View decor = w.getDecorView();
        decor.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int vis = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!c.dark) {
            vis |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) vis |= 0x00000010;
        }
        decor.setSystemUiVisibility(vis);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Build.VERSION.SDK_INT >= 26 ? Color.TRANSPARENT : 0x55000000);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c.bg);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(12), dp(16), dp(10));
        hBack = tv("→", 24, c.primary, true);
        hBack.setPadding(0, 0, dp(14), 0);
        hBack.setContentDescription("رجوع");
        hBack.setOnClickListener(new Act() { public void run() { goBack(); } });
        header.addView(hBack);
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        hTitle = tv("مستمسكاتي", 22, c.text, true);
        hSub = tv("", 13, c.sub, false);
        ht.addView(hTitle);
        ht.addView(hSub);
        header.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(4), dp(14), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        View line = new View(this);
        line.setBackgroundColor(c.border);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));
        nav = new LinearLayout(this);
        nav.setBackgroundColor(c.card);
        nav.setPadding(0, dp(4), 0, dp(4));
        String[][] items = {{"📂", "وثائقي"}, {"🗓️", "القادم"}, {"⚙️", "المزيد"}};
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView t = tv(items[i][0] + "\n" + items[i][1], 13, c.sub, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(6), 0, dp(6));
            t.setBackground(ripple(Color.TRANSPARENT, 12));
            t.setOnClickListener(new Act() { public void run() { showTab(idx); } });
            nav.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(nav);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
                return in.consumeSystemWindowInsets();
            }
        });
        setContentView(root);
    }

    void updateNav() {
        for (int i = 0; i < nav.getChildCount(); i++) {
            TextView t = (TextView) nav.getChildAt(i);
            t.setTextColor(i == tab ? c.primary : c.sub);
            t.setTypeface(null, i == tab ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    // ================================================================ navigation

    void showTab(int t) {
        tab = t;
        stack.clear();
        Runnable s;
        if (t == 1) s = new Act() { public void run() { screenUpcoming(); } };
        else if (t == 2) s = new Act() { public void run() { screenMore(); } };
        else s = new Act() { public void run() { screenHome(); } };
        current = s;
        s.run();
        updateNav();
        updateBack();
    }

    void open(Runnable screen) {
        if (current != null) stack.add(current);
        current = screen;
        screen.run();
        updateBack();
    }

    boolean goBack() {
        hideKeyboard();
        if (!stack.isEmpty()) {
            current = stack.remove(stack.size() - 1);
            current.run();
            updateBack();
            return true;
        }
        if (tab != 0) { showTab(0); return true; }
        return false;
    }

    void updateBack() {
        hBack.setVisibility(stack.isEmpty() ? View.GONE : View.VISIBLE);
        boolean need = !stack.isEmpty() || tab != 0;
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            Object disp = Activity.class.getMethod("getOnBackInvokedDispatcher").invoke(this);
            Class<?> cb = Class.forName("android.window.OnBackInvokedCallback");
            Class<?> dc = Class.forName("android.window.OnBackInvokedDispatcher");
            if (backCb == null) {
                backCb = Proxy.newProxyInstance(cb.getClassLoader(), new Class<?>[]{cb}, new InvocationHandler() {
                    public Object invoke(Object proxy, Method m, Object[] a) {
                        String n = m.getName();
                        if (n.equals("onBackInvoked")) { runOnUiThread(new Act() { public void run() { goBack(); } }); return null; }
                        if (n.equals("hashCode")) return System.identityHashCode(proxy);
                        if (n.equals("equals")) return a != null && a.length == 1 && proxy == a[0];
                        if (n.equals("toString")) return "MstBackCallback";
                        return null;
                    }
                });
            }
            if (need && !backRegistered) { dc.getMethod("registerOnBackInvokedCallback", int.class, cb).invoke(disp, 0, backCb); backRegistered = true; }
            else if (!need && backRegistered) { dc.getMethod("unregisterOnBackInvokedCallback", cb).invoke(disp, backCb); backRegistered = false; }
        } catch (Throwable ignored) {}
    }

    LinearLayout begin(String title, String sub) {
        body.removeAllViews();
        hTitle.setText(title);
        hSub.setText(sub == null ? "" : sub);
        hSub.setVisibility(sub == null || sub.isEmpty() ? View.GONE : View.VISIBLE);
        scroll.scrollTo(0, 0);
        return body;
    }

    // ================================================================ home

    int stColor(int st) { return st == Core.ST_EXPIRED ? c.red : st == Core.ST_SOON ? c.amber : st == Core.ST_OK ? c.green : c.sub; }
    int stBg(int st) { return st == Core.ST_EXPIRED ? c.redBg : st == Core.ST_SOON ? c.amberBg : st == Core.ST_OK ? c.greenBg : c.chip; }

    void screenHome() {
        begin("📂 مستمسكاتي", "وثائقك ووثائق عائلتك وتواريخ انتهائها");
        long today = Store.today();
        List<Core.Doc> all = store.docs();
        if (ownerFilter != null && !store.owners().contains(ownerFilter)) ownerFilter = null;

        notifBanner();

        if (all.isEmpty()) {
            LinearLayout e = card();
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView ic = tv("🪪🛂🚗", 40, c.text, false);
            ic.setGravity(Gravity.CENTER);
            e.addView(ic);
            TextView t = tv("لا تدع وثيقة تنتهي دون أن تنتبه", 18, c.text, true);
            t.setGravity(Gravity.CENTER);
            e.addView(t);
            TextView s = tv("أضف البطاقة الوطنية والجواز وإجازة السوق والسنوية لك ولعائلتك، وسنذكّرك قبل انتهائها. يمكنك تصوير الوثيقة ليُقرأ تاريخ الانتهاء تلقائياً.", 14, c.sub, false);
            s.setGravity(Gravity.CENTER);
            e.addView(s);
            e.addView(space(14));
            e.addView(button("➕ أضف أول وثيقة", 1, new Act() { public void run() { openEditor(null); } }));
            body.addView(e);
            return;
        }

        int ex = 0, soon = 0, ok = 0;
        for (Core.Doc d : all) {
            int st = Core.status(d, today);
            if (st == Core.ST_EXPIRED) ex++; else if (st == Core.ST_SOON) soon++; else if (st == Core.ST_OK) ok++;
        }
        LinearLayout sum = row();
        sum.addView(stat(ex, "منتهية", c.red, c.redBg), new LinearLayout.LayoutParams(0, -2, 1));
        sum.addView(gap());
        sum.addView(stat(soon, "قريبة", c.amber, c.amberBg), new LinearLayout.LayoutParams(0, -2, 1));
        sum.addView(gap());
        sum.addView(stat(ok, "سليمة", c.green, c.greenBg), new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(sum);
        body.addView(space(10));
        body.addView(button("➕ إضافة وثيقة", 1, new Act() { public void run() { openEditor(null); } }));
        body.addView(space(10));

        Set<String> owners = store.owners();
        if (owners.size() > 1) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = row();
            chips.addView(filterChip("الكل", ownerFilter == null, null));
            for (String o : owners) {
                boolean has = false;
                for (Core.Doc d : all) if (o.equals(d.owner == null ? "" : d.owner.trim())) has = true;
                if (has) chips.addView(filterChip(o, o.equals(ownerFilter), o));
            }
            hs.addView(chips);
            body.addView(hs);
            body.addView(space(10));
        }

        for (final Core.Doc d : Core.sorted(all, today)) {
            if (ownerFilter != null && !ownerFilter.equals(d.owner == null ? "" : d.owner.trim())) continue;
            body.addView(docCard(d, today));
        }
    }

    View stat(int n, String label, int fg, int bg) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(6), dp(10), dp(6), dp(10));
        l.setBackground(round(bg, 14, 0));
        TextView a = tv(String.valueOf(n), 22, fg, true);
        a.setGravity(Gravity.CENTER);
        l.addView(a);
        TextView b = tv(label, 13, fg, false);
        b.setGravity(Gravity.CENTER);
        l.addView(b);
        return l;
    }

    View filterChip(String label, boolean sel, final String value) {
        TextView t = tv(label, 13, sel ? c.onPrimary : c.text, sel);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setBackground(round(sel ? c.primary : c.chip, 18, sel ? 0 : c.border));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(dp(8));
        t.setLayoutParams(lp);
        t.setOnClickListener(new Act() { public void run() { ownerFilter = value; screenHome(); } });
        return t;
    }

    View docCard(final Core.Doc d, long today) {
        int st = Core.status(d, today);
        int left = Core.daysLeft(d, today);
        LinearLayout cd = card();
        cd.setOrientation(LinearLayout.HORIZONTAL);
        cd.setGravity(Gravity.CENTER_VERTICAL);
        cd.setBackground(ripple(c.card, 16));
        View bar = new View(this);
        bar.setBackground(round(stColor(st), 3, 0));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(5), dp(52));
        bl.setMarginEnd(dp(12));
        cd.addView(bar, bl);
        cd.addView(tv(Core.type(d.type).icon, 28, c.text, false));
        cd.addView(gap());
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(tv(d.displayTitle(), 16, c.text, true));
        String who = d.owner == null || d.owner.trim().isEmpty() ? "" : d.owner.trim() + " · ";
        t.addView(tv(who + (Core.parse(d.expiry) == Long.MIN_VALUE ? "بلا تاريخ انتهاء" : "تنتهي " + Core.pretty(d.expiry)), 13, c.sub, false));
        cd.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = tv(Core.leftText(left), 12, stColor(st), true);
        badge.setPadding(dp(10), dp(5), dp(10), dp(5));
        badge.setBackground(round(stBg(st), 14, 0));
        badge.setMaxWidth(dp(130));
        badge.setGravity(Gravity.CENTER);
        cd.addView(badge);
        cd.setOnClickListener(new Act() { public void run() { open(new Act() { public void run() { screenDetail(d.id); } }); } });
        return cd;
    }

    void notifBanner() {
        if (store.docs().isEmpty() || Reminders.canNotify(this)) return;
        LinearLayout b = card();
        b.setBackground(round(c.amberBg, 16, 0));
        b.addView(tv("🔕 الإشعارات متوقفة", 15, c.text, true));
        b.addView(tv("لن تصلك تذكيرات انتهاء الوثائق حتى تسمح بالإشعارات.", 13, c.text, false));
        b.addView(space(8));
        b.addView(smallButton("السماح بالإشعارات", new Act() { public void run() { askNotifications(true); } }));
        body.addView(b);
    }

    /** Asks for POST_NOTIFICATIONS (Android 13+), or opens the app's notification settings if it was refused. */
    void askNotifications(boolean openSettingsIfDenied) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            boolean asked = store.getBool(Store.K_ASKED, false);
            if (!asked || shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS")) {
                store.putBool(Store.K_ASKED, true);
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
                return;
            }
        }
        if (openSettingsIfDenied) {
            try {
                Intent i = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
                i.putExtra("android.provider.extra.APP_PACKAGE", getPackageName());
                i.putExtra("app_package", getPackageName());
                i.putExtra("app_uid", getApplicationInfo().uid);
                startActivity(i);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }
        }
    }

    // ================================================================ upcoming

    void screenUpcoming() {
        begin("🗓️ القادم", "ما ينتهي خلال السنة القادمة");
        long today = Store.today();
        List<Core.Doc> docs = Core.sorted(store.docs(), today);
        boolean any = false;
        List<Core.Doc> expired = new ArrayList<Core.Doc>();
        for (Core.Doc d : docs) if (Core.status(d, today) == Core.ST_EXPIRED) expired.add(d);
        if (!expired.isEmpty()) {
            body.addView(section("⛔ منتهية (" + expired.size() + ")"));
            for (Core.Doc d : expired) body.addView(docCard(d, today));
            any = true;
        }
        int lastKey = -1;
        for (Core.Doc d : docs) {
            int left = Core.daysLeft(d, today);
            if (left == Integer.MIN_VALUE || left < 0 || left > 366) continue;
            int[] cv = Core.civil(Core.parse(d.expiry));
            int key = cv[0] * 12 + cv[1];
            if (key != lastKey) { body.addView(section(Core.monthTitle(cv[0], cv[1]))); lastKey = key; }
            body.addView(docCard(d, today));
            any = true;
        }
        if (!any) body.addView(empty("🌿", "لا شيء ينتهي خلال السنة القادمة."));
    }

    // ================================================================ detail

    void screenDetail(final long id) {
        final Core.Doc d = store.find(id);
        if (d == null) { goBack(); return; }
        long today = Store.today();
        int st = Core.status(d, today);
        int left = Core.daysLeft(d, today);
        begin(Core.type(d.type).icon + " " + d.displayTitle(), d.owner);

        LinearLayout v = card();
        v.setBackground(round(stBg(st), 18, 0));
        v.addView(tv(Core.leftText(left), 22, stColor(st), true));
        v.addView(tv(Core.parse(d.expiry) == Long.MIN_VALUE ? "لم يُحدَّد تاريخ الانتهاء" : "تاريخ الانتهاء: " + Core.pretty(d.expiry), 15, c.text, false));
        body.addView(v);

        LinearLayout info = card();
        info.addView(kv("النوع", Core.type(d.type).name));
        if (d.owner != null && !d.owner.trim().isEmpty()) info.addView(kv("صاحب الوثيقة", d.owner.trim()));
        if (Core.parse(d.issue) != Long.MIN_VALUE) info.addView(kv("تاريخ الإصدار", Core.pretty(d.issue)));
        if (d.number != null && !d.number.trim().isEmpty()) {
            LinearLayout numRow = (LinearLayout) kv("رقم الوثيقة", Core.maskNumber(d.number));
            final TextView nv = (TextView) numRow.getChildAt(1);
            nv.setTextDirection(View.TEXT_DIRECTION_LTR);
            nv.setOnClickListener(new Act() { public void run() { nv.setText(nv.getText().toString().contains("•") ? d.number : Core.maskNumber(d.number)); } });
            info.addView(numRow);
            info.addView(tv("اضغط على الرقم لإظهاره أو إخفائه", 11, c.sub, false));
        }
        StringBuilder rs = new StringBuilder();
        for (int r : d.reminders) { if (rs.length() > 0) rs.append("، "); rs.append(Core.reminderLabel(r)); }
        info.addView(kv("التذكير", rs.length() == 0 ? "بلا تذكير" : rs.toString()));
        body.addView(info);
        if (d.notes != null && !d.notes.trim().isEmpty()) {
            LinearLayout n = card();
            n.addView(tv("ملاحظات", 14, c.sub, true));
            TextView nt = tv(d.notes, 15, c.text, false);
            nt.setTextIsSelectable(true);
            n.addView(nt);
            body.addView(n);
        }
        String hint = Core.type(d.type).hint;
        if (hint != null) {
            LinearLayout h = card();
            h.setBackground(round(c.chip, 16, 0));
            h.addView(tv("💡 " + hint, 13, c.text, false));
            body.addView(h);
        }

        body.addView(button("✅ جدّدتها: أدخل تاريخ الانتهاء الجديد", 1, new Act() { public void run() {
            pickDate("تاريخ الانتهاء الجديد", d.expiry, true, new DateCb() { void got(String ymd) {
                d.expiry = ymd; d.sent.clear(); d.updated = System.currentTimeMillis();
                store.upsert(d); toast("تم التحديث، سنذكّرك قبل الانتهاء القادم"); screenDetail(id);
            } });
        } }));
        body.addView(space(8));
        LinearLayout r1 = row();
        r1.addView(button("✏️ تعديل", 0, new Act() { public void run() { openEditor(d); } }), new LinearLayout.LayoutParams(0, -2, 1));
        r1.addView(gap());
        r1.addView(button("📅 للتقويم", 0, new Act() { public void run() { addToCalendar(d); } }), new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(r1);
        body.addView(space(8));
        if (isGovType(d.type)) {
            body.addView(button("🏛️ إجراءات التجديد على بوابة أور", 0, new Act() { public void run() {
                confirm("فتح بوابة أور؟", "سيُفتح موقع بوابة أور الحكومية (ur.gov.iq) في المتصفح، حيث تجد إجراءات تجديد الوثائق الحكومية ومتطلباتها كما تنشرها الجهات المختصة.",
                        new Act() { public void run() { openUrl(UR); } });
            } }));
            body.addView(space(8));
        }
        LinearLayout r2 = row();
        r2.addView(button("📤 مشاركة", 0, new Act() { public void run() { shareDoc(d); } }), new LinearLayout.LayoutParams(0, -2, 1));
        r2.addView(gap());
        r2.addView(button("🗑️ حذف", 0, new Act() { public void run() {
            confirm("حذف «" + d.displayTitle() + "»؟", "لا يمكن التراجع.", new Act() { public void run() { store.delete(id); toast("حُذفت"); goBack(); } });
        } }), new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(r2);
    }

    static boolean isGovType(String t) {
        return t.equals("national_id") || t.equals("passport") || t.equals("driving") || t.equals("vehicle") || t.equals("residence");
    }

    void addToCalendar(Core.Doc d) {
        long e = Core.parse(d.expiry);
        if (e == Long.MIN_VALUE) { toast("أدخل تاريخ الانتهاء أولاً"); return; }
        int[] cv = Core.civil(e);
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(cv[0], cv[1] - 1, cv[2], 9, 0);
        Intent i = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, cal.getTimeInMillis())
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                .putExtra(CalendarContract.Events.TITLE, "انتهاء " + d.displayTitle() + (d.owner == null || d.owner.trim().equals("أنا") ? "" : " (" + d.owner.trim() + ")"))
                .putExtra(CalendarContract.Events.DESCRIPTION, "تذكير من تطبيق مستمسكاتي");
        try { startActivity(i); } catch (Exception ex) { toast("لا يوجد تطبيق تقويم"); }
    }

    void shareDoc(Core.Doc d) {
        long today = Store.today();
        String who = d.owner == null || d.owner.trim().isEmpty() || d.owner.trim().equals("أنا") ? "" : " (" + d.owner.trim() + ")";
        String s = "📅 تذكير: " + d.displayTitle() + who + "\n" +
                (Core.parse(d.expiry) == Long.MIN_VALUE ? "" : "تاريخ الانتهاء: " + Core.pretty(d.expiry) + " (" + Core.leftText(Core.daysLeft(d, today)) + ")\n") +
                "من تطبيق مستمسكاتي";
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s);
        try { startActivity(Intent.createChooser(i, "مشاركة")); } catch (Exception e) { toast("لا يوجد تطبيق للمشاركة"); }
    }

    // ================================================================ editor

    void openEditor(Core.Doc existing) {
        if (existing == null) {
            edit = new Core.Doc();
            edit.id = System.currentTimeMillis();
            edit.type = "national_id";
            edit.reminders = Core.defaultReminders(edit.type);
            edit.owner = ownerFilter != null ? ownerFilter : "أنا";
            editIsNew = true;
        } else {
            edit = Store.fromJson(safeJson(existing));
            editIsNew = false;
        }
        open(new Act() { public void run() { screenEditor(); } });
    }

    static JSONObject safeJson(Core.Doc d) { try { return Store.toJson(d); } catch (Exception e) { return new JSONObject(); } }

    void captureFields() {
        if (titleEdit == null) return;
        edit.title = titleEdit.getText().toString().trim();
        edit.owner = ownerEdit.getText().toString().trim();
        edit.number = numberEdit.getText().toString().trim();
        edit.notes = notesEdit.getText().toString();
    }

    void screenEditor() {
        begin(editIsNew ? "إضافة وثيقة" : "تعديل الوثيقة", null);

        // Scan
        LinearLayout sc = card();
        sc.setBackground(round(c.chip, 16, c.border));
        sc.addView(tv("📷 اقرأ تاريخ الانتهاء من صورة الوثيقة", 15, c.text, true));
        sc.addView(tv("الجواز والبطاقة الوطنية: صوّر الصفحة أو الوجه الذي فيه الأسطر المقروءة آلياً (<<<). الصورة لا تُحفظ ولا تغادر هاتفك.", 12, c.sub, false));
        sc.addView(space(8));
        LinearLayout sr = row();
        sr.addView(button("📸 صوّر", 1, new Act() { public void run() { captureFields(); takePhoto(); } }), new LinearLayout.LayoutParams(0, -2, 1));
        sr.addView(gap());
        sr.addView(button("🖼️ من المعرض", 0, new Act() { public void run() { captureFields(); pickPhoto(); } }), new LinearLayout.LayoutParams(0, -2, 1));
        sc.addView(sr);
        scanBox = new LinearLayout(this);
        scanBox.setOrientation(LinearLayout.VERTICAL);
        sc.addView(scanBox);
        body.addView(sc);

        // Type
        LinearLayout tc = card();
        tc.addView(tv("نوع الوثيقة", 14, c.sub, true));
        tc.addView(space(6));
        LinearLayout r = null;
        for (int i = 0; i < Core.TYPES.length; i++) {
            if (i % 3 == 0) { r = row(); r.setPadding(0, 0, 0, dp(6)); tc.addView(r); }
            final Core.Type t = Core.TYPES[i];
            boolean sel = t.id.equals(edit.type);
            TextView ch = tv(t.icon + "\n" + t.name, 12, sel ? c.onPrimary : c.text, sel);
            ch.setGravity(Gravity.CENTER);
            ch.setPadding(dp(4), dp(8), dp(4), dp(8));
            ch.setBackground(round(sel ? c.primary : c.bg, 12, sel ? 0 : c.border));
            ch.setOnClickListener(new Act() { public void run() {
                captureFields();
                boolean wasDefault = java.util.Arrays.equals(edit.reminders, Core.defaultReminders(edit.type));
                edit.type = t.id;
                if (wasDefault) edit.reminders = Core.defaultReminders(t.id);
                screenEditorKeepScroll();
            } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 3 != 2) lp.setMarginEnd(dp(6));
            r.addView(ch, lp);
        }
        body.addView(tc);

        // Fields
        LinearLayout fc = card();
        fc.addView(label("الاسم (اختياري)"));
        titleEdit = edit(Core.type(edit.type).name, false);
        titleEdit.setText(edit.title);
        fc.addView(titleEdit);
        fc.addView(space(10));
        fc.addView(label("صاحب الوثيقة"));
        ownerEdit = edit("أنا، أو اسم أحد أفراد العائلة", false);
        ownerEdit.setText(edit.owner);
        fc.addView(ownerEdit);
        Set<String> owners = store.owners();
        if (owners.size() > 0) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = row();
            chips.setPadding(0, dp(6), 0, 0);
            for (final String o : owners) {
                TextView t = tv(o, 13, c.primary, false);
                t.setPadding(dp(12), dp(5), dp(12), dp(5));
                t.setBackground(round(c.chip, 16, c.border));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMarginEnd(dp(6));
                t.setLayoutParams(lp);
                t.setOnClickListener(new Act() { public void run() { ownerEdit.setText(o); } });
                chips.addView(t);
            }
            hs.addView(chips);
            fc.addView(hs);
        }
        fc.addView(space(12));
        fc.addView(label("تاريخ الانتهاء *"));
        expiryBtn = dateButton(edit.expiry, "اختر تاريخ الانتهاء");
        expiryBtn.setOnClickListener(new Act() { public void run() {
            pickDate("تاريخ الانتهاء", edit.expiry, true, new DateCb() { void got(String ymd) { edit.expiry = ymd; edit.sent.clear(); setDateText(expiryBtn, ymd, "اختر تاريخ الانتهاء"); } });
        } });
        fc.addView(expiryBtn);
        fc.addView(space(10));
        fc.addView(label("تاريخ الإصدار (اختياري)"));
        issueBtn = dateButton(edit.issue, "اختر تاريخ الإصدار");
        issueBtn.setOnClickListener(new Act() { public void run() {
            pickDate("تاريخ الإصدار", edit.issue, false, new DateCb() { void got(String ymd) { edit.issue = ymd; setDateText(issueBtn, ymd, "اختر تاريخ الإصدار"); } });
        } });
        fc.addView(issueBtn);
        fc.addView(space(10));
        fc.addView(label("رقم الوثيقة (اختياري، يبقى في هاتفك فقط)"));
        numberEdit = edit("", false);
        numberEdit.setText(edit.number);
        numberEdit.setTextDirection(View.TEXT_DIRECTION_LTR);
        numberEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        fc.addView(numberEdit);
        if ("bank_card".equals(edit.type)) fc.addView(tv("للبطاقات المصرفية: لا تكتب رقم البطاقة كاملاً؛ آخر 4 أرقام تكفي للتمييز.", 12, c.amber, false));
        body.addView(fc);

        // Reminders
        LinearLayout rc = card();
        rc.addView(tv("متى نذكّرك؟", 15, c.text, true));
        String hint = Core.type(edit.type).hint;
        if (hint != null) rc.addView(tv(hint, 12, c.sub, false));
        rc.addView(space(6));
        final Set<Integer> chosen = new LinkedHashSet<Integer>();
        for (int x : edit.reminders) chosen.add(x);
        LinearLayout rr = null;
        for (int i = 0; i < Core.REMINDER_CHOICES.length; i++) {
            if (i % 3 == 0) { rr = row(); rr.setPadding(0, 0, 0, dp(6)); rc.addView(rr); }
            final int val = Core.REMINDER_CHOICES[i];
            final TextView ch = tv("", 13, c.text, false);
            ch.setGravity(Gravity.CENTER);
            ch.setPadding(dp(4), dp(8), dp(4), dp(8));
            styleToggle(ch, Core.reminderLabel(val), chosen.contains(val));
            ch.setOnClickListener(new Act() { public void run() {
                if (chosen.contains(val)) chosen.remove(val); else chosen.add(val);
                styleToggle(ch, Core.reminderLabel(val), chosen.contains(val));
                List<Integer> l = new ArrayList<Integer>(chosen);
                java.util.Collections.sort(l, java.util.Collections.reverseOrder());
                edit.reminders = new int[l.size()];
                for (int k = 0; k < l.size(); k++) edit.reminders[k] = l.get(k);
                edit.sent.clear();
            } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 3 != 2) lp.setMarginEnd(dp(6));
            rr.addView(ch, lp);
        }
        rc.addView(tv("وبعد الانتهاء نذكّرك مرة كل شهر حتى تجدّدها.", 12, c.sub, false));
        body.addView(rc);

        LinearLayout nc = card();
        nc.addView(label("ملاحظات (اختياري)"));
        notesEdit = edit("مثلاً: ما أحتاجه للتجديد، مكان حفظ الوثيقة…", true);
        notesEdit.setText(edit.notes);
        nc.addView(notesEdit);
        body.addView(nc);

        body.addView(button("💾 حفظ", 1, new Act() { public void run() { saveEdit(); } }));
    }

    void screenEditorKeepScroll() {
        final int y = scroll.getScrollY();
        screenEditor();
        scroll.post(new Act() { public void run() { scroll.scrollTo(0, y); } });
    }

    void styleToggle(TextView t, String label, boolean on) {
        t.setText((on ? "✓ " : "") + label);
        t.setTextColor(on ? c.onPrimary : c.text);
        t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        t.setBackground(round(on ? c.primary : c.bg, 12, on ? 0 : c.border));
    }

    void saveEdit() {
        captureFields();
        if (Core.parse(edit.expiry) == Long.MIN_VALUE) { toast("اختر تاريخ الانتهاء"); expiryBtn.requestFocus(); scroll.smoothScrollTo(0, expiryBtn.getTop()); return; }
        if (edit.owner.isEmpty()) edit.owner = "أنا";
        long now = System.currentTimeMillis();
        if (editIsNew) edit.created = now;
        edit.updated = now;
        boolean first = store.docs().isEmpty();
        store.upsert(edit);
        Reminders.schedule(this);
        toast("حُفظت");
        final long id = edit.id;
        boolean wasNew = editIsNew;
        edit = null;
        if (wasNew) {
            showTab(0);
            if (first || !Reminders.canNotify(this)) askNotifications(false);
        } else {
            goBack();
        }
    }

    // ---------------------------------------------------------------- dates

    abstract static class DateCb { abstract void got(String ymd); }

    TextView dateButton(String ymd, String placeholder) {
        TextView b = tv("", 16, c.text, true);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), round(c.bg, 12, c.border), null));
        setDateText(b, ymd, placeholder);
        return b;
    }

    void setDateText(TextView b, String ymd, String placeholder) {
        boolean has = Core.parse(ymd) != Long.MIN_VALUE;
        b.setText("📅  " + (has ? Core.pretty(ymd) : placeholder));
        b.setTextColor(has ? c.text : c.sub);
    }

    void pickDate(String title, String current, boolean future, final DateCb cb) {
        long e = Core.parse(current);
        int[] cv;
        if (e != Long.MIN_VALUE) cv = Core.civil(e);
        else cv = Core.civil(Store.today() + (future ? 365 : 0));
        DatePickerDialog dp = new DatePickerDialog(this, dialogTheme(), new DatePickerDialog.OnDateSetListener() {
            public void onDateSet(DatePicker v, int y, int m, int d) { cb.got(Core.ymd(y, m + 1, d)); }
        }, cv[0], cv[1] - 1, cv[2]);
        dp.setTitle(title);
        dp.show();
    }

    // ---------------------------------------------------------------- photo scan

    void takePhoto() {
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, PhotoProvider.URI);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("photo", PhotoProvider.URI));
        try { startActivityForResult(i, REQ_CAMERA); } catch (Exception e) { toast("لا يوجد تطبيق كاميرا؛ اختر صورة من المعرض"); }
    }

    void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "اختر صورة الوثيقة"), REQ_GALLERY); } catch (Exception e) { toast("لا يوجد تطبيق لاختيار الصور"); }
    }

    void startScan(final Uri uri) {
        if (edit == null || scanBox == null) return;
        if (ocr == null) ocr = new OcrHelper(this);
        if (ocr.busy()) { toast("جارٍ قراءة صورة أخرى"); return; }
        scanBox.removeAllViews();
        scanBox.addView(space(10));
        final ImageView thumb = new ImageView(this);
        thumb.setAdjustViewBounds(true);
        thumb.setMaxHeight(dp(180));
        scanBox.addView(thumb, new LinearLayout.LayoutParams(-1, -2));
        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(3);
        pb.setProgressTintList(ColorStateList.valueOf(c.primary));
        scanBox.addView(pb, new LinearLayout.LayoutParams(-1, dp(10)));
        final TextView st = tv("جارٍ تجهيز الصورة…", 13, c.text, false);
        scanBox.addView(st);
        new Thread(new Runnable() {
            public void run() {
                final byte[] jpg = OcrHelper.prepareImage(MainActivity.this, uri);
                Bitmap t = null;
                if (jpg != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 4;
                    t = BitmapFactory.decodeByteArray(jpg, 0, jpg.length, o);
                }
                if (uri.equals(PhotoProvider.URI)) PhotoProvider.file(MainActivity.this).delete(); // never keep the document photo
                final Bitmap th = t;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing() || scanBox == null) return;
                        if (jpg == null) { scanFailed("تعذّر فتح الصورة."); return; }
                        if (th != null) thumb.setImageBitmap(th);
                        st.setText("جارٍ تجهيز قارئ النصوص (أول مرة أبطأ)…");
                        ocr.run(jpg, new OcrHelper.Listener() {
                            public void onProgress(int p, String s) {
                                pb.setProgress(Math.max(pb.getProgress(), Math.min(100, p)));
                                st.setText(("recognizing text".equals(s) ? "جارٍ قراءة الوثيقة… " : "جارٍ تجهيز القارئ… ") + p + "%");
                            }
                            public void onResult(String json) { scanDone(json); }
                        });
                    }
                });
            }
        }).start();
    }

    void scanFailed(String msg) {
        if (scanBox == null) return;
        scanBox.removeAllViews();
        scanBox.addView(space(8));
        TextView t = tv("⚠️ " + msg + " يمكنك إدخال التاريخ يدوياً، أو تجربة صورة أوضح ومستقيمة وبإضاءة جيدة.", 13, c.amber, false);
        scanBox.addView(t);
    }

    void scanDone(String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (!o.optBoolean("ok")) { scanFailed("timeout".equals(o.optString("error")) ? "استغرقت القراءة وقتاً طويلاً." : "تعذّرت قراءة الصورة على هذا الجهاز."); return; }
            DocScan.Result r = DocScan.scan(o.optString("text", ""), Store.today());
            if (!r.found()) { scanFailed("لم نجد تاريخ انتهاء واضحاً في الصورة."); return; }
            captureFields();
            edit.expiry = r.expiry;
            edit.sent.clear();
            if (!r.issue.isEmpty() && edit.issue.isEmpty()) edit.issue = r.issue;
            if (!r.number.isEmpty() && edit.number.isEmpty() && !"bank_card".equals(r.type)) edit.number = r.number;
            if (!r.type.isEmpty() && (editIsNew || "other".equals(edit.type))) {
                boolean wasDefault = java.util.Arrays.equals(edit.reminders, Core.defaultReminders(edit.type));
                edit.type = r.type;
                if (wasDefault) edit.reminders = Core.defaultReminders(r.type);
            }
            screenEditor();
            scanBox.removeAllViews();
            scanBox.addView(space(10));
            LinearLayout res = new LinearLayout(this);
            res.setOrientation(LinearLayout.VERTICAL);
            res.setPadding(dp(12), dp(10), dp(12), dp(10));
            boolean strong = r.source == DocScan.SRC_MRZ && r.checked;
            res.setBackground(round(strong ? c.greenBg : c.amberBg, 12, 0));
            res.addView(tv((strong ? "✔️ " : "⚠️ ") + "وجدنا تاريخ الانتهاء: " + Core.pretty(r.expiry), 15, strong ? c.green : c.amber, true));
            res.addView(tv(r.sourceText(), 12, c.text, false));
            if (!r.issue.isEmpty()) res.addView(tv("وتاريخ الإصدار: " + Core.pretty(r.issue), 12, c.text, false));
            if (!r.type.isEmpty()) res.addView(tv("نوع الوثيقة: " + Core.type(r.type).name, 12, c.text, false));
            res.addView(tv("ملأنا الحقول أدناه؛ راجعها ثم اضغط «حفظ».", 12, c.sub, false));
            scanBox.addView(res);
        } catch (Exception e) {
            scanFailed("تعذّرت قراءة الصورة.");
        }
    }

    // ================================================================ more

    void screenMore() {
        begin("⚙️ المزيد", null);
        LinearLayout n = card();
        n.addView(tv("🔔 التذكيرات", 16, c.text, true));
        boolean can = Reminders.canNotify(this);
        n.addView(tv(can ? "الإشعارات مفعّلة." : "الإشعارات متوقفة؛ لن تصلك التذكيرات.", 13, can ? c.green : c.red, false));
        int h = store.getInt(Store.K_HOUR, 10), m = store.getInt(Store.K_MIN, 0);
        n.addView(space(8));
        n.addView(smallButton("🕙 وقت التذكير اليومي: " + String.format(Locale.US, "%02d:%02d", h, m), new Act() { public void run() { pickTime(); } }));
        n.addView(space(6));
        LinearLayout r = row();
        if (!can) { r.addView(smallButton("السماح بالإشعارات", new Act() { public void run() { askNotifications(true); } })); r.addView(gap()); }
        r.addView(smallButton("🔔 إشعار تجريبي", new Act() { public void run() {
            if (!Reminders.canNotify(MainActivity.this)) { askNotifications(true); return; }
            Reminders.notify(MainActivity.this, 99, "🔔 تجربة", "هكذا ستصلك تذكيرات مستمسكاتي.", 0);
        } }));
        n.addView(r);
        n.addView(space(6));
        n.addView(tv("يفحص التطبيق وثائقك مرة يومياً قرابة هذا الوقت. قد يؤخر وضع توفير البطارية التذكير قليلاً.", 12, c.sub, false));
        body.addView(n);

        LinearLayout b = card();
        b.addView(tv("💾 النسخ الاحتياطي", 16, c.text, true));
        b.addView(tv("وثائقك محفوظة في هاتفك فقط. احفظ نسخة في ملف لتنقلها إلى هاتف جديد.", 13, c.sub, false));
        b.addView(space(8));
        LinearLayout br = row();
        br.addView(button("⬇️ حفظ نسخة", 0, new Act() { public void run() { startExport(); } }), new LinearLayout.LayoutParams(0, -2, 1));
        br.addView(gap());
        br.addView(button("⬆️ استعادة", 0, new Act() { public void run() { startImport(); } }), new LinearLayout.LayoutParams(0, -2, 1));
        b.addView(br);
        b.addView(tv("الملف غير مشفّر وفيه بيانات وثائقك؛ احفظه في مكان آمن.", 12, c.amber, false));
        body.addView(b);

        LinearLayout a = card();
        a.addView(tv("🎨 المظهر", 16, c.text, true));
        a.addView(radios(new String[]{"حسب النظام", "فاتح", "داكن"}, store.getInt(Store.K_THEME, 0), new Pick() { void pick(int i) { store.putInt(Store.K_THEME, i); restart(); } }));
        a.addView(space(6));
        a.addView(tv("حجم الخط", 14, c.text, true));
        a.addView(radios(new String[]{"عادي", "كبير", "كبير جداً"}, store.getInt(Store.K_TEXT, 0), new Pick() { void pick(int i) { store.putInt(Store.K_TEXT, i); restart(); } }));
        a.addView(space(6));
        a.addView(toggle("منع لقطات الشاشة", "يحمي بيانات وثائقك من التصوير وتسجيل الشاشة", Store.K_SECURE, false, new Act() { public void run() { restart(); } }));
        body.addView(a);

        body.addView(menuItem("🏛️", "بوابة أور الحكومية", "إجراءات تجديد الوثائق الحكومية ومتطلباتها", new Act() { public void run() { openUrl(UR); } }));
        body.addView(menuItem("🔒", "الخصوصية", "أين تُحفظ بياناتك ولماذا يطلب التطبيق الإشعارات", new Act() { public void run() {
            open(new Act() { public void run() { screenPrivacy(); } }); } }));
        body.addView(menuItem("📣", "شارك التطبيق", "انشره بين أهلك وأصدقائك", new Act() { public void run() {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                    "📂 «مستمسكاتي»: تطبيق مجاني يذكّرك قبل انتهاء البطاقة الوطنية والجواز وإجازة السوق والسنوية لك ولعائلتك، ويقرأ تاريخ الانتهاء من صورة الوثيقة. يعمل دون إنترنت.\n" + REPO + "/releases");
            startActivity(Intent.createChooser(i, "مشاركة"));
        } }));
        body.addView(menuItem("💬", "اقتراح أو مشكلة", "ساعدنا في تحسين التطبيق", new Act() { public void run() { openUrl(REPO + "/issues"); } }));
        body.addView(menuItem("ℹ️", "عن التطبيق", "الإصدار والمطوّر والترخيص", new Act() { public void run() {
            open(new Act() { public void run() { screenAbout(); } }); } }));
        body.addView(space(6));
        body.addView(button("🗑️ حذف كل البيانات", 0, new Act() { public void run() {
            confirm("حذف كل الوثائق والإعدادات؟", "لا يمكن التراجع. احفظ نسخة احتياطية أولاً إن أردت.", new Act() { public void run() { store.clearAll(); restart(); } });
        } }));
    }

    void pickTime() {
        new TimePickerDialog(this, dialogTheme(), new TimePickerDialog.OnTimeSetListener() {
            public void onTimeSet(TimePicker v, int h, int m) {
                store.putInt(Store.K_HOUR, h); store.putInt(Store.K_MIN, m);
                Reminders.schedule(MainActivity.this);
                screenMore();
            }
        }, store.getInt(Store.K_HOUR, 10), store.getInt(Store.K_MIN, 0), true).show();
    }

    void startExport() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "mustamsakati-backup-" + Core.ymd(Store.today()) + ".json");
        try { startActivityForResult(i, REQ_EXPORT); } catch (Exception e) { toast("تعذّر فتح مدير الملفات"); }
    }

    void doExport(Uri u) {
        try {
            OutputStream out = getContentResolver().openOutputStream(u, "w");
            out.write(store.exportJson().getBytes("UTF-8"));
            out.close();
            toast("حُفظت النسخة الاحتياطية");
        } catch (Exception e) { toast("تعذّر الحفظ"); }
    }

    void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, REQ_IMPORT); } catch (Exception e) { toast("تعذّر فتح مدير الملفات"); }
    }

    void doImport(Uri u) {
        try {
            InputStream in = getContentResolver().openInputStream(u);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); total += n; if (total > 5_000_000) break; }
            in.close();
            int k = store.importJson(new String(bo.toByteArray(), "UTF-8"));
            if (k < 0) toast("هذا الملف ليس نسخة احتياطية من مستمسكاتي");
            else { toast("استُعيدت " + k + " وثيقة"); Reminders.schedule(this); showTab(0); }
        } catch (Exception e) { toast("تعذّرت القراءة"); }
    }

    void screenPrivacy() {
        begin("🔒 الخصوصية", null);
        LinearLayout cd = card();
        cd.addView(bullet("لا يملك التطبيق صلاحية الإنترنت: بيانات وثائقك لا تغادر هاتفك أبداً."));
        cd.addView(bullet("صورة الوثيقة تُقرأ داخل الهاتف (Tesseract مدمج) ثم تُحذف فوراً؛ لا تُحفظ ولا تُرفع."));
        cd.addView(bullet("التصوير يتم عبر تطبيق الكاميرا نفسه، لذلك لا يطلب التطبيق صلاحية الكاميرا ولا الوصول إلى صورك."));
        cd.addView(bullet("البيانات محفوظة داخل التطبيق ولا تدخل في النسخ الاحتياطي السحابي؛ للنقل استخدم «حفظ نسخة»."));
        cd.addView(bullet("لا إعلانات، لا تتبّع، لا حسابات."));
        body.addView(cd);
        LinearLayout p = card();
        p.addView(tv("الصلاحيتان الوحيدتان", 15, c.text, true));
        p.addView(bullet("الإشعارات: لتصلك التذكيرات."));
        p.addView(bullet("التشغيل بعد إعادة تشغيل الهاتف: لإعادة ضبط موعد الفحص اليومي فقط."));
        body.addView(p);
        LinearLayout l = card();
        l.setBackground(round(c.amberBg, 16, 0));
        l.addView(tv("حدود بصراحة", 15, c.text, true));
        l.addView(tv("قراءة التاريخ من الصورة قد تخطئ، خاصة مع الصور المائلة أو المعتمة أو الأرقام الهندية (١٢٣). الأسطر المقروءة آلياً في الجواز والبطاقة الوطنية فيها أرقام تحقق تجعل القراءة موثوقة، وما عداها راجعه دائماً. التذكير يعتمد على نظام الهاتف، وقد تؤخره بعض أوضاع توفير البطارية.", 13, c.text, false));
        body.addView(l);
    }

    void screenAbout() {
        begin("ℹ️ عن التطبيق", null);
        String ver = "1.0";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        LinearLayout cd = card();
        cd.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView ic = tv("📂", 48, c.text, false);
        ic.setGravity(Gravity.CENTER);
        cd.addView(ic);
        TextView n = tv("مستمسكاتي · Mustamsakati", 20, c.primary, true);
        n.setGravity(Gravity.CENTER);
        cd.addView(n);
        TextView d = tv("تذكير بانتهاء وثائقك ووثائق عائلتك", 14, c.sub, false);
        d.setGravity(Gravity.CENTER);
        cd.addView(d);
        cd.addView(space(10));
        cd.addView(kv("الإصدار", ver));
        cd.addView(kv("التطوير", "م. مصطفى صادق الجميلي"));
        cd.addView(kv("الترخيص", "MIT · مفتوح المصدر"));
        body.addView(cd);
        body.addView(button("🌐 صفحة المشروع على GitHub", 1, new Act() { public void run() { openUrl(REPO); } }));
        body.addView(space(10));
        TextView disc = tv("مشروع شخصي مستقل، ولا يمثّل أي جهة حكومية. رابط بوابة أور يفتح الموقع الرسمي كما هو، والتطبيق لا ينسخ محتواه.", 12, c.sub, false);
        disc.setGravity(Gravity.CENTER);
        body.addView(disc);
    }

    // ================================================================ UI kit

    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    TextView tv(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * scale);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setLineSpacing(0, 1.12f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    TextView label(String s) {
        TextView t = tv(s, 13, c.sub, true);
        t.setPadding(0, 0, 0, dp(4));
        return t;
    }

    GradientDrawable round(int color, float r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    Drawable ripple(int color, float r) {
        int rc = c.dark ? 0x33FFFFFF : 0x22000000;
        return new RippleDrawable(ColorStateList.valueOf(rc), color == Color.TRANSPARENT ? null : round(color, r, c.dark || color == Color.TRANSPARENT ? 0 : c.border), round(Color.WHITE, r, 0));
    }

    LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(c.card, 16, c.dark ? 0 : c.border));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        l.setLayoutParams(lp);
        return l;
    }

    LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); return l; }

    View space(int h) { View v = new View(this); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h))); return v; }

    View gap() { View v = new View(this); v.setLayoutParams(new LinearLayout.LayoutParams(dp(8), 1)); return v; }

    TextView button(String label, int style, View.OnClickListener l) {
        TextView b = tv(label, 15, style == 1 ? c.onPrimary : c.primary, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(12), dp(12), dp(12));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(c.dark ? 0x44FFFFFF : 0x33000000),
                round(style == 1 ? c.primary : c.chip, 12, style == 1 ? 0 : c.border), null));
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return b;
    }

    TextView smallButton(String label, View.OnClickListener l) {
        TextView b = tv(label, 13, c.primary, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(7), dp(12), dp(7));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(c.dark ? 0x44FFFFFF : 0x33000000), round(c.chip, 10, c.border), null));
        b.setOnClickListener(l);
        return b;
    }

    TextView section(String s) {
        TextView t = tv(s, 16, c.text, true);
        t.setPadding(dp(4), dp(8), 0, dp(8));
        return t;
    }

    View bullet(String s) {
        LinearLayout r = row();
        r.setPadding(0, dp(4), 0, dp(4));
        r.addView(tv("•  ", 15, c.primary, true));
        r.addView(tv(s, 14, c.text, false), new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    View kv(String k, String v) {
        LinearLayout r = row();
        r.setPadding(0, dp(6), 0, 0);
        r.addView(tv(k, 14, c.sub, false), new LinearLayout.LayoutParams(0, -2, 1));
        TextView vv = tv(v, 14, c.text, true);
        vv.setMaxWidth(dp(220));
        r.addView(vv);
        return r;
    }

    View menuItem(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout cd = card();
        cd.setOrientation(LinearLayout.HORIZONTAL);
        cd.setGravity(Gravity.CENTER_VERTICAL);
        cd.setBackground(ripple(c.card, 16));
        cd.addView(tv(icon, 24, c.text, false));
        cd.addView(gap());
        cd.addView(gap());
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(tv(title, 16, c.text, true));
        t.addView(tv(sub, 13, c.sub, false));
        cd.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        cd.addView(tv("‹", 22, c.sub, false));
        cd.setOnClickListener(l);
        return cd;
    }

    View empty(String icon, String msg) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, dp(60), 0, dp(60));
        TextView i = tv(icon, 44, c.sub, false);
        i.setGravity(Gravity.CENTER);
        l.addView(i);
        TextView m = tv(msg, 15, c.sub, false);
        m.setGravity(Gravity.CENTER);
        l.addView(m);
        return l;
    }

    EditText edit(String hint, boolean multi) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(c.sub);
        e.setTextColor(c.text);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * scale);
        e.setBackground(round(c.bg, 12, c.border));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        if (multi) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
            e.setMaxLines(8);
            e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            e.setSingleLine(true);
        }
        return e;
    }

    abstract static class Pick { abstract void pick(int i); }

    View radios(String[] labels, int sel, final Pick p) {
        RadioGroup g = new RadioGroup(this);
        for (int i = 0; i < labels.length; i++) {
            RadioButton b = new RadioButton(this);
            b.setId(1000 + i);
            b.setText(labels[i]);
            b.setTextColor(c.text);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15 * scale);
            b.setButtonTintList(ColorStateList.valueOf(c.primary));
            b.setPadding(dp(6), dp(6), 0, dp(6));
            g.addView(b);
        }
        g.check(1000 + sel);
        g.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int id) { p.pick(id - 1000); }
        });
        return g;
    }

    View toggle(String title, String sub, final String key, boolean def, final Runnable after) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(tv(title, 15, c.text, true));
        t.addView(tv(sub, 12, c.sub, false));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this);
        s.setChecked(store.getBool(key, def));
        s.setThumbTintList(ColorStateList.valueOf(c.primary));
        s.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { store.putBool(key, on); if (after != null) after.run(); }
        });
        r.addView(s);
        return r;
    }

    int dialogTheme() { return c.dark ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert; }

    void confirm(String title, String msg, final Runnable yes) {
        new AlertDialog.Builder(this, dialogTheme()).setTitle(title).setMessage(msg)
                .setPositiveButton("نعم", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { yes.run(); } })
                .setNegativeButton("إلغاء", null).show();
    }

    void restart() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        finish();
        overridePendingTransition(0, 0);
        startActivity(i);
        overridePendingTransition(0, 0);
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    void openUrl(String u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { toast("لا يوجد متصفح"); }
    }

    void hideKeyboard() {
        View f = getCurrentFocus();
        if (f != null) {
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
            f.clearFocus();
        }
    }
}
