// SPDX-License-Identifier: GPL-3.0-or-later
// Modified for OpenDroid, 2026-12 (see NOTICE.md).

package dev.idroid.panel;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The installs on this phone, one record each: an iPhone per model and system version, and one
 * of every other device. A record says which directory holds that root, so several iPhones
 * (files/instances/&lt;id&gt;) can sit beside each other, and an install that predates the records
 * keeps its own directory (files/ itself for the phone, files/pad/ and so on) without moving a
 * byte. files/instance names the one the app is now.
 */
final class Instances {

    static final class Instance {
        String id;
        String dir;          // relative to files/, "" for files/ itself
        String kind;         // Device.name()
        String model = "";
        String version = "";
        String build = "";
        String url = "";
        String panel = "";   // "1125x2001@489", the phone's own screen
        String members = ""; // the IPSW members a phone's download found
        String sizes = "";
        long bytes;
        long created;        // ms, the order the list shows

        boolean is(Device d) {
            return d != null && d.name().equals(kind);
        }
    }

    private static final String POINTER = "instance";
    /** The install a system was last opened on: the pointer moves when one is made, this does not. */
    private static final String OPENED = "last-open";
    private static final String MARKER = ".migrated";

    private static volatile List<Instance> cache;
    private static volatile String cacheDir;
    private static volatile Instance activeCache;
    private static String lastApplied;
    private static boolean migrating;

    private Instances() { }

    // ---- records ----

    static File root(Context c) {
        return new File(c.getFilesDir(), "instances");
    }

    static File record(Context c, String id) {
        return new File(root(c), id + ".txt");
    }

    static File home(Context c, Instance i) {
        File files = c.getFilesDir();
        File home = i == null || i.dir == null || i.dir.isEmpty() ? files : new File(files, i.dir);
        home.mkdirs();
        return home;
    }

    static boolean installed(Instance i, Context c) {
        return i != null && new File(home(c, i), "root/sbin/launchd").exists();
    }

    static Device kind(Instance i) {
        try {
            return Device.valueOf(i.kind);
        } catch (RuntimeException e) {
            return Device.PHONE;
        }
    }

    static synchronized void invalidate() {
        cache = null;
        activeCache = null;
        cacheDir = null;
    }

    static synchronized List<Instance> list(Context c) {
        String where = c.getFilesDir().getPath();
        if (cache != null && where.equals(cacheDir)) return cache;
        if (!migrating) ensure(c);
        List<Instance> now = new ArrayList<>();
        File[] files = root(c).listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.getName().endsWith(".txt")) continue;
                Instance i = read(f);
                if (i != null) now.add(i);
            }
        }
        now.sort((a, b) -> a.created != b.created ? Long.compare(a.created, b.created) : a.id.compareTo(b.id));
        cache = now;
        cacheDir = where;
        return now;
    }

    static Instance byId(Context c, String id) {
        if (id == null) return null;
        for (Instance i : list(c)) if (i.id.equals(id)) return i;
        return null;
    }

    /** The install the app is now, or null on a phone that has none yet. */
    static Instance active(Context c) {
        Instance here = activeCache;
        String where = c.getFilesDir().getPath();
        if (here != null && where.equals(cacheDir)) return here;
        List<Instance> all = list(c);
        if (all.isEmpty()) return null;
        String id = text(new File(c.getFilesDir(), POINTER));
        Instance found = null;
        if (id != null) {
            for (Instance i : all) if (i.id.equals(id.trim())) found = i;
        }
        if (found == null) found = all.get(0);
        activeCache = found;
        cacheDir = where;
        return found;
    }

    /** The install of that kind the app would use: the active one, then the oldest. */
    static Instance forKind(Context c, Device d) {
        List<Instance> all = list(c);
        Instance active = active(c);
        if (active != null && active.is(d)) return active;
        for (Instance i : all) if (i.is(d)) return i;
        return null;
    }

    static boolean anyInstalled(Context c, Device d) {
        for (Instance i : list(c)) if (i.is(d) && installed(i, c)) return true;
        return false;
    }

    // ---- choosing and making ----

    /** The system of this install was opened: the one to open by itself next time (LaunchPrefs). */
    static void opened(Context c, String id) {
        if (id == null) return;
        write(new File(c.getFilesDir(), OPENED), id);
    }

    /** The install whose system was opened last, or null when none was ever opened here. */
    static Instance lastOpened(Context c) {
        String id = text(new File(c.getFilesDir(), OPENED));
        if (id == null) return null;
        for (Instance i : list(c)) if (i.id.equals(id.trim())) return i;
        return null;
    }

    static synchronized void activate(Context c, String id) {
        Instance i = byId(c, id);
        if (i == null) return;
        Instance before = active(c);
        boolean moves = before != null && !before.id.equals(i.id);
        // The settings of a device are that device's: the ones in use now go back into the
        // install they were made for, and the one being opened brings its own.
        if (moves) saveProfile(c, before.id);
        boolean fresh = !hasProfile(c, i.id);
        write(new File(c.getFilesDir(), POINTER), i.id);
        activeCache = i;
        if (fresh) {
            if (anyProfile(c)) clearSettings(c);   // a device of its own starts as it comes
            saveProfile(c, i.id);                  // the first install keeps the settings there were
        }
        loadProfile(c, i.id);
        Device.refresh(c);
    }

    // ---- the settings one install keeps ----

    /**
     * The panel and the phone display are settings of a device, not of the app: a size or a
     * dynamic island set on one install must stay on it when another one is opened. They are
     * kept in the same files they always were while an install is open, and copied to and from
     * "instances-prefs" as the app moves between installs.
     */
    private static final String PROFILES = "instances-prefs";
    private static final String[] DEVICE_FILES = {"panel", PhoneDisplay.PREFS};
    private static final String PROFILE = "<profile>";

    private static android.content.SharedPreferences profiles(Context c) {
        return c.getSharedPreferences(PROFILES, Context.MODE_PRIVATE);
    }

    private static boolean hasProfile(Context c, String id) {
        return id != null && profiles(c).contains(id + "|" + PROFILE);
    }

    private static boolean anyProfile(Context c) {
        for (String k : profiles(c).getAll().keySet()) if (k.endsWith("|" + PROFILE)) return true;
        return false;
    }

    /** What the settings in use now are worth, one string each: "type|value". */
    private static String encode(Object v) {
        if (v instanceof Boolean) return "b|" + v;
        if (v instanceof Integer) return "i|" + v;
        if (v instanceof Long) return "l|" + v;
        if (v instanceof Float) return "f|" + v;
        if (v instanceof String) return "s|" + v;
        if (v instanceof java.util.Set) {
            StringBuilder b = new StringBuilder("S|");
            boolean first = true;
            for (Object o : (java.util.Set<?>) v) {
                if (!first) b.append('\n');
                b.append(o);
                first = false;
            }
            return b.toString();
        }
        return null;
    }

    private static void decode(android.content.SharedPreferences.Editor e, String key, String v) {
        if (v.length() < 2) return;
        String body = v.substring(2);
        try {
            switch (v.charAt(0)) {
                case 'b': e.putBoolean(key, "true".equals(body)); break;
                case 'i': e.putInt(key, Integer.parseInt(body)); break;
                case 'l': e.putLong(key, Long.parseLong(body)); break;
                case 'f': e.putFloat(key, Float.parseFloat(body)); break;
                case 's': e.putString(key, body); break;
                case 'S': {
                    java.util.Set<String> set = new java.util.LinkedHashSet<>();
                    if (!body.isEmpty()) java.util.Collections.addAll(set, body.split("\n"));
                    e.putStringSet(key, set);
                    break;
                }
                default: break;
            }
        } catch (RuntimeException ignored) { }
    }

    /** Copies the settings in use now into that install's profile. */
    private static void saveProfile(Context c, String id) {
        if (id == null) return;
        android.content.SharedPreferences p = profiles(c);
        android.content.SharedPreferences.Editor e = p.edit();
        String prefix = id + "|";
        for (String k : p.getAll().keySet()) if (k.startsWith(prefix)) e.remove(k);
        for (String f : DEVICE_FILES) {
            for (java.util.Map.Entry<String, ?> en
                    : c.getSharedPreferences(f, Context.MODE_PRIVATE).getAll().entrySet()) {
                String v = encode(en.getValue());
                if (v != null) e.putString(prefix + f + "/" + en.getKey(), v);
            }
        }
        e.putString(prefix + PROFILE, "1");
        e.commit();
    }

    /** Makes the settings in use the ones that install has, and no others. */
    private static void loadProfile(Context c, String id) {
        if (id == null) return;
        android.content.SharedPreferences p = profiles(c);
        for (String f : DEVICE_FILES) {
            android.content.SharedPreferences target =
                    c.getSharedPreferences(f, Context.MODE_PRIVATE);
            String prefix = id + "|" + f + "/";
            java.util.Map<String, String> want = new java.util.HashMap<>();
            for (java.util.Map.Entry<String, ?> en : p.getAll().entrySet()) {
                String k = en.getKey();
                if (k.startsWith(prefix) && en.getValue() instanceof String) {
                    want.put(k.substring(prefix.length()), (String) en.getValue());
                }
            }
            android.content.SharedPreferences.Editor e = target.edit();
            for (String k : target.getAll().keySet()) if (!want.containsKey(k)) e.remove(k);
            for (java.util.Map.Entry<String, String> en : want.entrySet()) {
                decode(e, en.getKey(), en.getValue());
            }
            e.commit();
        }
    }

    /** Hands a new install the settings a device comes with, not the last one's. */
    private static void clearSettings(Context c) {
        for (String f : DEVICE_FILES) {
            c.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }

    /** The install is gone: its settings go with it. */
    private static void forgetProfile(Context c, String id) {
        if (id == null) return;
        android.content.SharedPreferences p = profiles(c);
        android.content.SharedPreferences.Editor e = p.edit();
        String prefix = id + "|";
        for (String k : p.getAll().keySet()) if (k.startsWith(prefix)) e.remove(k);
        e.commit();
    }

    /**
     * The install for a picked device: an iPhone per model and version, its own directory; the
     * other devices keep the one directory each and are made only once.
     */
    static synchronized Instance create(Context c, Device kind, String model, String version, String build,
                                        long bytes, String url, String panel) {
        ensure(c);
        if (kind != Device.PHONE) {
            for (Instance i : list(c)) {
                if (i.is(kind)) {
                    activate(c, i.id);
                    return i;
                }
            }
            Instance i = new Instance();
            i.id = kind.name().toLowerCase(Locale.ROOT);
            i.dir = kind.subdirectory() == null ? "" : kind.subdirectory();
            i.kind = kind.name();
            i.model = kind.model;
            i.version = version == null || version.isEmpty() ? kind.version : version;
            i.build = build == null || build.isEmpty() ? kind.build : build;
            i.created = System.currentTimeMillis();
            save(c, i);
            activate(c, i.id);
            return i;
        }
        // A phone: the same model and version is the same install, whichever directory it has.
        Instance same = null;
        for (Instance i : list(c)) {
            if (i.is(Device.PHONE) && model.equals(i.model) && version != null && version.equals(i.version)) same = i;
        }
        if (same == null) {
            Instance i = new Instance();
            i.id = "phone-" + model.toLowerCase(Locale.ROOT).replace(',', '-') + "-" + version;
            i.dir = "instances/" + i.id;
            i.kind = Device.PHONE.name();
            i.model = model;
            i.version = version == null ? "" : version;
            i.build = build == null ? "" : build;
            i.panel = panel == null ? "" : panel;
            i.url = url == null ? "" : url;
            i.bytes = bytes;
            i.created = System.currentTimeMillis();
            save(c, i);
            same = i;
        } else {
            if (build != null && !build.isEmpty()) same.build = build;
            if (panel != null && !panel.isEmpty()) same.panel = panel;
            if (url != null && !url.isEmpty()) same.url = url;
            if (bytes > 0) same.bytes = bytes;
            save(c, same);
        }
        activate(c, same.id);
        return same;
    }

    /** The install is gone: its record goes too, and the app moves to another one. */
    static synchronized void forget(Context c, String id) {
        if (id == null) return;
        record(c, id).delete();
        File pointer = new File(c.getFilesDir(), POINTER);
        String now = text(pointer);
        if (now != null && now.trim().equals(id)) pointer.delete();
        forgetProfile(c, id);
        invalidate();
        // The app moves to another install: the settings in use were that one's, so the next
        // one brings its own.
        Instance next = active(c);
        if (next != null && !next.id.equals(id)) {
            if (!hasProfile(c, next.id)) saveProfile(c, next.id);
            loadProfile(c, next.id);
        }
        Device.refresh(c);
    }

    static synchronized void save(Context c, Instance i) {
        StringBuilder b = new StringBuilder();
        b.append("id=").append(i.id).append('\n');
        b.append("dir=").append(i.dir == null ? "" : i.dir).append('\n');
        b.append("kind=").append(i.kind).append('\n');
        b.append("model=").append(i.model == null ? "" : i.model).append('\n');
        b.append("version=").append(i.version == null ? "" : i.version).append('\n');
        b.append("build=").append(i.build == null ? "" : i.build).append('\n');
        b.append("panel=").append(i.panel == null ? "" : i.panel).append('\n');
        b.append("url=").append(i.url == null ? "" : i.url).append('\n');
        b.append("bytes=").append(i.bytes).append('\n');
        b.append("members=").append(i.members == null ? "" : i.members).append('\n');
        b.append("sizes=").append(i.sizes == null ? "" : i.sizes).append('\n');
        b.append("created=").append(i.created).append('\n');
        root(c).mkdirs();
        write(record(c, i.id), b.toString());
        invalidate();
    }

    /** The install the app is now, for Device.apply. */
    static synchronized void markApplied(String id) {
        lastApplied = id;
    }

    static synchronized boolean applied(String id) {
        return id != null && id.equals(lastApplied);
    }

    private static Instance read(File f) {
        String text = text(f);
        if (text == null) return null;
        Instance i = new Instance();
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
            switch (k) {
                case "id": i.id = v; break;
                case "dir": i.dir = v; break;
                case "kind": i.kind = v; break;
                case "model": i.model = v; break;
                case "version": i.version = v; break;
                case "build": i.build = v; break;
                case "panel": i.panel = v; break;
                case "url": i.url = v; break;
                case "bytes": try { i.bytes = Long.parseLong(v); } catch (NumberFormatException ignored) { } break;
                case "members": i.members = v; break;
                case "sizes": i.sizes = v; break;
                case "created": try { i.created = Long.parseLong(v); } catch (NumberFormatException ignored) { } break;
                default: break;
            }
        }
        if (i.id == null || i.id.isEmpty()) {
            i.id = f.getName().substring(0, f.getName().length() - 4);
        }
        if (i.kind == null) i.kind = Device.PHONE.name();
        return i;
    }

    // ---- the installs that predate the records ----

    private static synchronized void ensure(Context c) {
        File dir = root(c);
        if (new File(dir, MARKER).exists()) return;
        migrating = true;
        try {
            migrate(c, dir);
        } finally {
            migrating = false;
        }
    }

    private static void migrate(Context c, File dir) {
        dir.mkdirs();
        File files = c.getFilesDir();
        long order = 0;

        // The phone used files/ itself, its firmware in files/iphone.txt.
        File iphone = new File(files, "iphone.txt");
        if (new File(files, "root").isDirectory() || iphone.isFile()) {
            Instance p = new Instance();
            p.id = Device.PHONE.name().toLowerCase(Locale.ROOT);
            p.dir = "";
            p.kind = Device.PHONE.name();
            p.model = Device.PHONE.model;
            p.version = Device.PHONE.version;
            p.build = Device.PHONE.build;
            if (iphone.isFile()) readPhone(p, iphone);
            p.created = order++;
            save(c, p);
        }

        for (Device d : new Device[] {Device.PAD, Device.MAC, Device.WATCH, Device.TV, Device.HOMEVIEW}) {
            File home = d.subdirectory() == null ? files : new File(files, d.subdirectory());
            if (!new File(home, "root").isDirectory()) continue;
            Instance i = new Instance();
            i.id = d.name().toLowerCase(Locale.ROOT);
            i.dir = d.subdirectory() == null ? "" : d.subdirectory();
            i.kind = d.name();
            i.model = d.model;
            i.version = d.version;
            i.build = d.build;
            i.created = order++;
            save(c, i);
        }

        // files/device named the device by model; keep that as the active install.
        String legacy = text(new File(files, "device"));
        if (legacy != null && !legacy.trim().isEmpty()) {
            String wanted = legacy.trim();
            for (Instance i : list(c)) {
                if (wanted.equals(i.model) || wanted.equals(i.id)) {
                    write(new File(files, POINTER), i.id);
                    break;
                }
            }
        }
        invalidate();
        write(new File(dir, MARKER), "1");
    }

    /** files/iphone.txt: model, version, build, url, bytes, panel, members, sizes. */
    private static void readPhone(Instance p, File f) {
        String text = text(f);
        if (text == null) return;
        for (String line : text.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
            switch (k) {
                case "model": if (!v.isEmpty()) p.model = v; break;
                case "version": if (!v.isEmpty()) p.version = v; break;
                case "build": p.build = v; break;
                case "url": p.url = v; break;
                case "panel": p.panel = v; break;
                case "bytes": try { p.bytes = Long.parseLong(v); } catch (NumberFormatException ignored) { } break;
                case "members": p.members = v; break;
                case "sizes": p.sizes = v; break;
                default: break;
            }
        }
    }

    // ---- files ----

    static String text(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static void write(File f, String text) {
        try {
            File parent = f.getParentFile();
            if (parent != null) parent.mkdirs();
            Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.w("iDroid", "cannot write " + f, e);
        }
    }
}