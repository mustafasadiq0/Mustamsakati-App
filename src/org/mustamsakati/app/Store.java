package org.mustamsakati.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mustamsakati.app.core.Core;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Local-only storage. Documents live in a private JSON file; nothing leaves the device unless the user exports. */
final class Store {
    static final String K_THEME = "theme", K_TEXT = "text_size", K_SECURE = "block_screens", K_HOUR = "notify_hour", K_MIN = "notify_min",
            K_ASKED = "asked_notif";
    private static final String FILE = "docs.json";

    private final Context ctx;
    private final SharedPreferences p;

    Store(Context c) {
        ctx = c.getApplicationContext();
        p = ctx.getSharedPreferences("mustamsakati", Context.MODE_PRIVATE);
    }

    int getInt(String k, int def) { return p.getInt(k, def); }
    void putInt(String k, int v) { p.edit().putInt(k, v).apply(); }
    boolean getBool(String k, boolean def) { return p.getBoolean(k, def); }
    void putBool(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }

    static long today() {
        Calendar c = Calendar.getInstance();
        return Core.epochDay(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    // ---------------------------------------------------------------- JSON

    static JSONObject toJson(Core.Doc d) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", d.id);
        o.put("type", d.type);
        o.put("title", d.title);
        o.put("owner", d.owner);
        o.put("number", d.number);
        o.put("issue", d.issue);
        o.put("expiry", d.expiry);
        o.put("notes", d.notes);
        JSONArray r = new JSONArray();
        for (int x : d.reminders) r.put(x);
        o.put("reminders", r);
        JSONArray s = new JSONArray();
        for (String x : d.sent) s.put(x);
        o.put("sent", s);
        o.put("created", d.created);
        o.put("updated", d.updated);
        return o;
    }

    static Core.Doc fromJson(JSONObject o) {
        Core.Doc d = new Core.Doc();
        d.id = o.optLong("id", System.nanoTime());
        d.type = o.optString("type", "other");
        d.title = o.optString("title", "");
        d.owner = o.optString("owner", "أنا");
        d.number = o.optString("number", "");
        d.issue = o.optString("issue", "");
        d.expiry = o.optString("expiry", "");
        d.notes = o.optString("notes", "");
        JSONArray r = o.optJSONArray("reminders");
        if (r != null) {
            d.reminders = new int[r.length()];
            for (int i = 0; i < r.length(); i++) d.reminders[i] = r.optInt(i);
        }
        JSONArray s = o.optJSONArray("sent");
        if (s != null) for (int i = 0; i < s.length(); i++) d.sent.add(s.optString(i));
        d.created = o.optLong("created");
        d.updated = o.optLong("updated");
        return d;
    }

    // ---------------------------------------------------------------- docs

    synchronized List<Core.Doc> docs() {
        List<Core.Doc> out = new ArrayList<Core.Doc>();
        try {
            FileInputStream in = ctx.openFileInput(FILE);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONArray a = new JSONArray(new String(bo.toByteArray(), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o != null) out.add(fromJson(o));
            }
        } catch (Exception ignored) {}
        return out;
    }

    synchronized void saveAll(List<Core.Doc> list) {
        try {
            JSONArray a = new JSONArray();
            for (Core.Doc d : list) a.put(toJson(d));
            FileOutputStream out = ctx.openFileOutput(FILE + ".tmp", Context.MODE_PRIVATE);
            out.write(a.toString().getBytes("UTF-8"));
            out.close();
            // atomic-ish replace
            java.io.File tmp = ctx.getFileStreamPath(FILE + ".tmp");
            java.io.File dst = ctx.getFileStreamPath(FILE);
            if (!tmp.renameTo(dst)) {
                FileOutputStream o2 = ctx.openFileOutput(FILE, Context.MODE_PRIVATE);
                o2.write(a.toString().getBytes("UTF-8"));
                o2.close();
            }
        } catch (Exception ignored) {}
    }

    Core.Doc find(long id) {
        for (Core.Doc d : docs()) if (d.id == id) return d;
        return null;
    }

    void upsert(Core.Doc doc) {
        List<Core.Doc> l = docs();
        boolean found = false;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id == doc.id) { l.set(i, doc); found = true; }
        if (!found) l.add(doc);
        saveAll(l);
    }

    void delete(long id) {
        List<Core.Doc> l = docs();
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == id) l.remove(i);
        saveAll(l);
    }

    Set<String> owners() {
        Set<String> s = new LinkedHashSet<String>();
        s.add("أنا");
        for (Core.Doc d : docs()) if (d.owner != null && !d.owner.trim().isEmpty()) s.add(d.owner.trim());
        return s;
    }

    // ---------------------------------------------------------------- backup

    String exportJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("app", "Mustamsakati");
        o.put("version", 1);
        o.put("exported", System.currentTimeMillis());
        JSONArray a = new JSONArray();
        for (Core.Doc d : docs()) a.put(toJson(d));
        o.put("docs", a);
        return o.toString(2);
    }

    /** Merges docs from a backup (same id is replaced). Returns how many were imported, or -1 if not a valid backup. */
    int importJson(String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (!"Mustamsakati".equals(o.optString("app"))) return -1;
            JSONArray a = o.getJSONArray("docs");
            List<Core.Doc> l = docs();
            int n = 0;
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null) continue;
                Core.Doc d = fromJson(x);
                boolean rep = false;
                for (int k = 0; k < l.size(); k++) if (l.get(k).id == d.id) { l.set(k, d); rep = true; }
                if (!rep) l.add(d);
                n++;
            }
            saveAll(l);
            return n;
        } catch (Exception e) {
            return -1;
        }
    }

    void clearAll() {
        ctx.deleteFile(FILE);
        p.edit().clear().apply();
    }
}
