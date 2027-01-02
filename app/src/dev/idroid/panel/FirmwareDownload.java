// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipException;

/**
 * The firmware, from Apple's servers: of the IPSW (a zip archive, the phone's 11.4 GB) only
 * the members iDroid uses, read with byte ranges: the System volume's image, the OS cryptex's
 * (the shared cache; a watch has none) and the device tree. Which they are is the Device's. Each goes to files/firmware/NAME.part
 * in chunks of CHUNK bytes, up to the number the user chose at a time (FirmwareConnections;
 * Apple's servers give one connection only so much speed); files/firmware/NAME.part.chunks
 * says how much of each chunk is on the storage, so a download goes on from where it stopped.
 * When all are there, its CRC (the zip's) is checked and it is renamed NAME. Where Apple has
 * only an OTA update (Device.ota) that is the one member, the whole file. Run by
 * DownloadService; the guide shows `status`.
 */
final class FirmwareDownload {
    private static final String TAG = "iDroid";

    /** What is downloaded of the firmware of the device the app is now (Device has its members). */
    static long total(Context c) {
        return Device.current(c).downloadTotal();
    }

    enum Phase { IDLE, CONNECTING, DOWNLOADING, WAITING, VERIFYING, PAUSED, DONE, FAILED }

    /** What the guide and the notification show; written by the download's thread. */
    static final class Status {
        volatile Phase phase = Phase.IDLE;
        volatile long done;
        volatile double speed;     // bytes a second, smoothed
        volatile int open;         // ranges under way: the connections on screen, the count chosen
        volatile int retryIn;      // seconds, while WAITING
        volatile boolean metered;  // while WAITING: for a network that is not metered
        volatile String error;     // while FAILED
        volatile boolean noSpace;  // while FAILED
    }

    static final Status status = new Status();

    /** A member is fetched in chunks of about this size when nothing on the storage says otherwise. */
    private static final long CHUNK = 32L << 20;
    /** The share of a member one connection takes: never less than this, nor more. */
    private static final long MIN_SHARE = 1L << 20, MAX_SHARE = 64L << 20;
    /** What the member under way is split into: what one connection fetches. Set per member. */
    private long chunk = CHUNK;
    /** Lines written to the chunk list since its last sync; the sync is batched, not per chunk. */
    private int logRows;

    private final Context context;
    private final Device device;  // whose firmware this downloads
    private final int rangeConnections;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final long deadlineNanos;  // 0 when unbounded
    /** The guide said that the network is metered, and the user started this on it: any will do. */
    private final boolean anyNetwork;
    private volatile boolean stopped;
    private volatile boolean timedOut;
    /** The count changed while a member was under way: the ranges stop, and it starts again split. */
    private volatile boolean resplit;
    private final Set<HttpURLConnection> connections = Collections.synchronizedSet(new HashSet<>());
    private String etag;

    FirmwareDownload(Context c, boolean anyNetwork) {
        context = c.getApplicationContext();
        device = Device.current(context);
        rangeConnections = FirmwareConnectionChooser.get(context);
        connectTimeoutMs = 20000;
        readTimeoutMs = 30000;
        deadlineNanos = 0;
        this.anyNetwork = anyNetwork;
    }

    private FirmwareDownload(Device device, int connectTimeoutMs, int readTimeoutMs, long deadlineNanos) {
        this.context = null;
        this.device = device;
        this.rangeConnections = 1;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.deadlineNanos = deadlineNanos;
        this.anyNetwork = true;  // its caller looks at the network
    }

    /** Whether the network Android would use now is metered. A lost one, or one it says nothing of, is not. */
    static boolean metered(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
            // Android calls a VPN metered unless its app says otherwise, on Wi-Fi as well: by what it runs over.
            return caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    && (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                        || caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
        } catch (RuntimeException e) {  // some phones throw here
            return false;
        }
    }

    static File dir(Context c) {
        return new File(Kernel.home(c), "firmware");
    }

    /** Where a member goes, whole and checked. */
    static File file(Context c, String member) {
        return new File(dir(c), member.substring(member.lastIndexOf('/') + 1));
    }

    private static File part(Context c, String member) {
        return new File(file(c, member).getPath() + ".part");
    }

    /**
     * How much of each chunk of a member's .part is on the storage: a line "I" for chunk I
     * whole, "I+N" for its first N bytes (where a stopped download left it).
     */
    private static File chunks(Context c, String member) {
        return new File(file(c, member).getPath() + ".part.chunks");
    }

    /** What one connection's share of the member is: the size the .part was split with. */
    private static File share(Context c, String member) {
        return new File(file(c, member).getPath() + ".part.share");
    }

    /**
     * The share a .part under way was written with, or 0 when nothing says: a download started by
     * an earlier build is split at {@link #CHUNK}, and one this build starts writes its own.
     */
    private static long storedShare(Context c, String member) {
        File f = share(c, member);
        if (!f.isFile()) return 0;
        try {
            long n = Long.parseLong(new String(readAll(f), StandardCharsets.US_ASCII).trim());
            return n > 0 ? n : 0;
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    /**
     * How many ranges this download runs at once: the count chosen now, not the one it was
     * started with — a setting changed under a running download takes effect at the next
     * member, or at the next resume of this one, which is split again to fit it.
     */
    private int connections() {
        return context == null ? rangeConnections : FirmwareConnectionChooser.get(context);
    }

    /** The share of a member this download gives each connection: so that all of them have work. */
    private long shareOf(long size, int connections) {
        long share = (size + connections - 1) / connections;
        return Math.max(MIN_SHARE, Math.min(MAX_SHARE, Math.max(1, Math.min(size, share))));
    }

    private static long chunkSize(long size, long chunk, int i) {
        return Math.min(size, (i + 1) * chunk) - i * chunk;
    }

    private static int chunkCount(long size, long chunk) {
        return (int) ((size + chunk - 1) / chunk);
    }

    /**
     * Writes the member's progress in `to` sized chunks out of the log of `from` sized ones. The
     * bytes are already where they go in the .part; only the record of what is there changes.
     */
    private static void resplit(Context c, String member, long size, long from, long to) throws Failed {
        long[] old = chunksGot(c, member, size, from);
        List<long[]> spans = new ArrayList<>();   // {start, end} of what is on the storage
        for (int i = 0; i < old.length; i++) {
            if (old[i] <= 0) continue;
            long start = i * from, end = start + old[i];
            if (!spans.isEmpty() && spans.get(spans.size() - 1)[1] == start) {
                spans.get(spans.size() - 1)[1] = end;
            } else {
                spans.add(new long[] {start, end});
            }
        }
        StringBuilder b = new StringBuilder();
        for (int j = 0, n = chunkCount(size, to); j < n; j++) {
            long start = j * to, whole = chunkSize(size, to, j);
            long got = coveredTo(spans, start, start + whole);
            if (got >= whole) b.append(j).append('\n');
            else if (got > 0) b.append(j).append('+').append(got).append('\n');
        }
        File list = chunks(c, member), next = new File(list.getPath() + ".new");
        try (FileOutputStream o = new FileOutputStream(next)) {
            o.write(b.toString().getBytes(StandardCharsets.US_ASCII));
            o.getFD().sync();
        } catch (IOException e) {
            Failed failure = new Failed("cannot write the chunks of " + member, isNoSpace(e));
            failure.initCause(e);
            throw failure;
        }
        if (!next.renameTo(list)) throw new Failed("cannot rename " + next, false);
    }

    /** How many bytes of [from, to) are on the storage before the first hole. */
    private static long coveredTo(List<long[]> spans, long from, long to) {
        long at = from;
        for (long[] s : spans) {
            if (s[1] <= at) continue;
            if (s[0] > at) break;
            at = Math.min(to, s[1]);
            if (at >= to) break;
        }
        return at - from;
    }

    /**
     * How many bytes, from its start, of each chunk of the member's .part are there. A .part
     * without a list is one an earlier build wrote from its start, as far as its length.
     */
    private static long[] chunksGot(Context c, String member, long size, long chunk) throws Failed {
        File part = part(c, member), list = chunks(c, member);
        long[] got = new long[chunkCount(size, chunk)];
        if (!part.exists()) return got;
        long have = part.length();
        if (have > size) return got;  // not this member's
        if (!list.exists()) {
            for (int i = 0; i < got.length; i++)
                got[i] = Math.max(0, Math.min(chunkSize(size, chunk, i), have - i * chunk));
            return got;
        }
        String text;
        try {
            text = new String(readAll(list), StandardCharsets.US_ASCII);
        } catch (IOException e) {
            // Zero progress tells fetch to discard the part and its log.
            Failed failure = new Failed("cannot read " + list.getName(), isNoSpace(e));
            failure.initCause(e);
            throw failure;
        }
        // Only lines ended by a newline: one cut short when the app was ended ("1" of "12",
        // "12+3" of "12+33554432") says more than is there. What it was about is fetched again.
        for (String line : text.substring(0, text.lastIndexOf('\n') + 1).split("\n")) {
            try {
                int plus = line.indexOf('+');
                int i = Integer.parseInt(plus < 0 ? line : line.substring(0, plus));
                if (i < 0 || i >= got.length) continue;
                long n = plus < 0 ? chunkSize(size, chunk, i) : Long.parseLong(line.substring(plus + 1));
                if (n >= 0 && n <= chunkSize(size, chunk, i)) {
                    // A progress record cannot vouch for bytes past the end of a truncated part.
                    got[i] = Math.max(got[i], Math.min(n, have - i * chunk));
                }
            } catch (NumberFormatException e) {
                // not a line of this format: ignored
            }
        }
        return got;
    }

    private static long bytes(long[] got) {
        long n = 0;
        for (long g : got) n += g;
        return n;
    }

    /** A failed read can leave files to discard even when no bytes can be counted. */
    static boolean hasDownload(Context c) {
        for (String m : Device.current(c).members)
            if (file(c, m).exists() || part(c, m).exists() || chunks(c, m).exists() || share(c, m).exists())
                return true;
        return false;
    }

    static boolean downloaded(Context c) {
        String[] members = Device.current(c).members;
        if (members == null) return false;   // a chosen phone's own: known once its archive is read
        for (String m : members) if (!file(c, m).exists()) return false;
        return true;
    }

    /** How much is on the device: what the guide shows before a download starts again. */
    static long have(Context c) {
        String[] members = Device.current(c).members;
        long[] sizes = Device.current(c).sizes;
        if (members == null || sizes == null) return 0;
        long n = 0;
        for (int i = 0; i < members.length; i++) {
            String m = members[i];
            long size = sizes[i];
            try {
                long chunk = storedShare(c, m);
                n += file(c, m).exists() ? size : bytes(chunksGot(c, m, size, chunk == 0 ? CHUNK : chunk));
            } catch (Failed unreadable) {
                // Only count known progress here. The download reports the failure.
            }
        }
        return n;
    }

    static void delete(Context c) {
        String[] members = Device.current(c).members;
        if (members != null) for (String m : members) deleteMember(c, m);
        status.phase = Phase.IDLE;
        status.done = 0;
    }

    static boolean deleteMember(Context c, String member) {
        File list = chunks(c, member);
        File part = part(c, member);
        boolean deleted = true;
        for (File f : new File[] {part, new File(part.getPath() + ".inflated"), list, new File(list.getPath() + ".new"),
                share(c, member), file(c, member)}) {
            if (!f.delete() && f.exists()) {
                Log.w(TAG, "cannot delete " + f);
                deleted = false;
            }
        }
        return deleted;
    }

    /** Ends the download where it is (from any thread); run() returns with PAUSED. */
    void stop() {
        stopped = true;
        disconnectAll();
    }

    private void disconnectAll() {
        HttpURLConnection[] open;
        synchronized (connections) {
            open = connections.toArray(new HttpURLConnection[0]);
        }
        for (HttpURLConnection c : open) c.disconnect();
        status.open = 0;
    }

    /** On the set that stop() disconnects, and on the status as the count the screen shows. */
    private void track(HttpURLConnection c) {
        connections.add(c);
        status.open = connections.size();
    }

    private void untrack(HttpURLConnection c) {
        connections.remove(c);
        status.open = connections.size();
        c.disconnect();
    }

    private static synchronized void addDone(long n) {
        status.done += n;
    }

    private static final class Stopped extends IOException { }

    /** The count changed under the download: it goes on, split the new way, where it stopped. */
    private static final class Resplit extends IOException { }

    /** A download that trying again would not mend. */
    private static final class Failed extends IOException {
        final boolean noSpace;

        Failed(String why, boolean noSpace) {
            super(why);
            this.noSpace = noSpace;
        }
    }

    /** The download began on a network that is not metered, and there is only a metered one now. */
    private static final class Metered extends IOException {
        Metered() {
            super("the network is metered now");
        }
    }

    /** Downloads what is missing; returns when it is all there, paused, or failed for good. */
    void run() {
        status.error = null;
        status.noSpace = false;
        status.speed = 0;
        status.open = 0;
        status.done = have(context);
        int wait = 2;
        while (true) {
            status.phase = Phase.CONNECTING;
            status.done = have(context);  // less what chunks cut short by a failure had of themselves
            try {
                dir(context).mkdirs();
                List<Member> plan = plan();
                for (Member m : plan) {
                    if (file(context, m.name).exists()) continue;
                    fetch(m);
                    wait = 2;
                }
                status.phase = Phase.DONE;
                return;
            } catch (Stopped e) {
                status.phase = Phase.PAUSED;
                return;
            } catch (Resplit e) {
                status.speed = 0;   // the count changed: on at once, in ranges that fit it
                wait = 2;
            } catch (Failed e) {
                Log.e(TAG, "firmware download failed", e);
                status.error = e.getMessage();
                status.noSpace = e.noSpace;
                status.phase = Phase.FAILED;
                return;
            } catch (IOException e) {
                if (stopped) {
                    status.phase = Phase.PAUSED;
                    return;
                }
                if (isNoSpace(e)) {
                    status.error = e.getMessage();
                    status.noSpace = true;
                    status.phase = Phase.FAILED;
                    return;
                }
                // The network, most likely: again, after a while that grows to half a minute.
                Log.w(TAG, "firmware download: " + e + "; again in " + wait + " s");
                status.speed = 0;
                status.metered = e instanceof Metered;
                status.phase = Phase.WAITING;
                for (int s = wait; s > 0 && !stopped; s--) {
                    status.retryIn = s;
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException x) {
                        stop();
                    }
                }
                if (stopped) {
                    status.phase = Phase.PAUSED;
                    return;
                }
                wait = Math.min(wait * 2, 30);
            }
        }
    }

    private static boolean isNoSpace(IOException e) {
        String m = String.valueOf(e.getMessage());
        return m.contains("ENOSPC") || m.contains("No space left");
    }

    // ---- the archive ----

    private static final long NO_CRC = -1;

    static final class Member {
        String name;
        int method;       // 0 stored, 8 deflated
        long crc, size, compressedSize, header;  // crc: or NO_CRC; header: the local header's offset
        long data;        // the data's offset, from the local header
    }

    /** The members to fetch, where they are in the archive, from its end (the central directory). */
    private List<Member> plan() throws IOException {
        return plan(null);
    }

    private List<Member> plan(String onlyMember) throws IOException {
        etag = null;
        if (device.ota()) {
            // An encrypted Apple Archive, fetched whole. fwprep checks all of it as it reads it.
            if (!"AEA1".equals(new String(get(0, 4), StandardCharsets.US_ASCII)))
                throw new Failed("not an encrypted Apple Archive", false);
            Member m = new Member();
            m.name = device.members[0];
            m.size = m.compressedSize = device.ipswSize;
            m.crc = NO_CRC;
            return Collections.singletonList(m);
        }
        long tailFrom = FirmwareRange.tailStart(device.ipswSize, 65536);
        byte[] tail = get(tailFrom, (int) (device.ipswSize - tailFrom));  // also takes the archive's strong ETag, if any
        ByteBuffer b = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN);
        int eocd = FirmwareRange.findEocd(b);
        if (eocd < 0) throw new Failed("not a zip archive", false);
        long cdSize = b.getInt(eocd + 12) & 0xffffffffL, cdOffset = b.getInt(eocd + 16) & 0xffffffffL;
        if (cdOffset == 0xffffffffL || cdSize == 0xffffffffL) {
            // ZIP64: its locator just before the end record gives its own end record.
            int loc = eocd - 20;
            if (loc < 0 || b.getInt(loc) != 0x07064b50) throw new Failed("no ZIP64 end record", false);
            long z = b.getLong(loc + 8);
            byte[] rec = get(z, 56);
            ByteBuffer r = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN);
            if (r.getInt(0) != 0x06064b50) throw new Failed("bad ZIP64 end record", false);
            cdSize = r.getLong(40);
            cdOffset = r.getLong(48);
        }
        if (cdSize <= 0 || cdSize > (16 << 20)) throw new Failed("central directory of " + cdSize + " bytes", false);
        if (cdOffset < 0 || cdOffset > device.ipswSize || cdSize > device.ipswSize - cdOffset)
            throw new Failed("central directory outside archive", false);
        ByteBuffer cd = ByteBuffer.wrap(get(cdOffset, (int) cdSize)).order(ByteOrder.LITTLE_ENDIAN);
        // The table of names is a memory, not a rule. It can be a model picked before the archive
        // was ever read, a table that came down with another model of the same kind, or a build
        // Apple re-released under the same version — and then one name of it is not in the archive
        // any more. The archive itself says what it holds (the rule fwprep's install follows), so
        // a table that does not match it is replaced rather than obeyed.
        List<Member> plan = null;
        if (onlyMember != null) {
            plan = named(cd, onlyMember);
        } else if (device.members != null && device.sizes != null) {
            plan = table(cd);
        }
        if (plan == null && onlyMember == null) plan = derive(cd);
        if (plan == null) throw new Failed("the archive lacks members iDroid needs", false);
        // The smallest first: what goes wrong with the archive shows in seconds, not after gigabytes.
        java.util.Collections.sort(plan, (x, y) -> Long.compare(x.compressedSize, y.compressedSize));
        for (Member m : plan) {
            ByteBuffer h = ByteBuffer.wrap(get(m.header, 30)).order(ByteOrder.LITTLE_ENDIAN);
            try {
                m.data = FirmwareRange.memberDataOffset(h, m.header, m.compressedSize, device.ipswSize);
            } catch (IOException e) {
                throw new Failed(e.getMessage() + ": " + m.name, false);
            }
        }
        return plan;
    }

    /** One member, by name: what a retry of a single file asks for. Null when the archive has no such name. */
    private List<Member> named(ByteBuffer cd, String onlyMember) throws IOException {
        Set<String> wanted = new HashSet<>();
        wanted.add(onlyMember);
        List<FirmwareRange.ZipEntryInfo> entries;
        try {
            entries = FirmwareRange.parseCentralDirectory(cd, device.ipswSize, wanted);
        } catch (IOException e) {
            throw new Failed(e.getMessage(), false);
        }
        for (FirmwareRange.ZipEntryInfo e : entries) {
            if (!onlyMember.equals(e.name)) continue;
            if (e.method != 0 && e.method != 8) throw new Failed(e.name + " is not as expected", false);
            return new ArrayList<>(Collections.singletonList(member(e)));
        }
        return null;
    }

    /** The members the table names, with the sizes it remembers. Null when the archive differs from it. */
    private List<Member> table(ByteBuffer cd) throws IOException {
        Set<String> wanted = new HashSet<>();
        Collections.addAll(wanted, device.members);
        List<FirmwareRange.ZipEntryInfo> entries;
        try {
            entries = FirmwareRange.parseCentralDirectory(cd, device.ipswSize, wanted);
        } catch (IOException e) {
            throw new Failed(e.getMessage(), false);
        }
        List<Member> plan = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (FirmwareRange.ZipEntryInfo entry : entries) {
            for (int i = 0; i < device.members.length; i++) {
                if (!device.members[i].equals(entry.name)) continue;
                if (!seen.add(entry.name)) throw new Failed("duplicate member " + entry.name, false);
                if (entry.compressedSize != device.sizes[i] || (entry.method != 0 && entry.method != 8))
                    return null;
                plan.add(member(entry));
            }
        }
        return plan.size() == device.members.length ? plan : null;
    }

    /**
     * The members read from the archive's own names, which then become the table: the rule below is
     * what fwprep's install follows, so this is the answer whether or not a table was there before.
     */
    private List<Member> derive(ByteBuffer cd) throws IOException {
        List<FirmwareRange.ZipEntryInfo> entries;
        try {
            entries = FirmwareRange.parseCentralDirectory(cd, device.ipswSize, null);
        } catch (IOException e) {
            throw new Failed(e.getMessage(), false);
        }
        if (device.members != null)
            Log.w(TAG, "firmware: the archive is not " + String.join(" ", device.members) + ", reading its own names");
        List<Member> all = new ArrayList<>();
        for (FirmwareRange.ZipEntryInfo e : entries) all.add(member(e));
        List<Member> picked = chooseByRule(all);
        device.members = new String[picked.size()];
        device.sizes = new long[picked.size()];
        for (int i = 0; i < picked.size(); i++) {
            device.members[i] = picked.get(i).name;
            device.sizes[i] = picked.get(i).compressedSize;
        }
        // The weights are one per member of the table that was there: positions no longer mean it.
        device.installWeights = null;
        if (context != null) Device.saveMembers(context);
        return picked;
    }

    private static Member member(FirmwareRange.ZipEntryInfo e) {
        Member m = new Member();
        m.name = e.name;
        m.method = e.method;
        m.crc = e.crc;
        m.compressedSize = e.compressedSize;
        m.size = e.size;
        m.header = e.header;
        return m;
    }

    /**
     * The members of a firmware the app has no table for: its device tree, its system volume (the
     * largest image) and, when there is one over 512 MB, the OS cryptex beside it.
     */
    private static List<Member> chooseByRule(List<Member> all) throws IOException {
        Member tree = null, app = null;
        List<Member> images = new ArrayList<>();
        for (Member m : all) {
            if (m.name.startsWith("Firmware/all_flash/DeviceTree.") && m.name.endsWith(".im4p")) {
                if (tree != null) throw new Failed("the archive has two device trees", false);
                tree = m;
            } else if (m.name.indexOf('/') < 0 && m.name.endsWith(".dmg")) {
                // The App cryptex: plain, small, and the one GuestFiles backfills when a root
                // was installed without it.
                if (app == null || m.size < app.size) app = m;
            } else if (m.name.indexOf('/') < 0 && m.name.endsWith(".dmg.aea")) {
                images.add(m);
            }
        }
        if (tree == null) throw new Failed("the archive has no device tree", false);
        if (images.isEmpty()) throw new Failed("the archive has no system image", false);
        if (tree.method != 0 && tree.method != 8) throw new Failed("the device tree is stored oddly", false);
        images.sort((x, y) -> Long.compare(y.size, x.size));
        Member system = images.get(0);
        if (system.size < 1073741824L || (system.method != 0 && system.method != 8))
            throw new Failed("the archive's largest image is not a system image", false);
        List<Member> plan = new ArrayList<>();
        plan.add(tree);
        if (app != null) plan.add(app);
        if (images.size() > 1 && images.get(1).size > 536870912L) plan.add(images.get(1));
        plan.add(system);
        StringBuilder names = new StringBuilder();
        for (Member m : plan) names.append(m.name.substring(m.name.lastIndexOf('/') + 1)).append(' ');
        Log.i(TAG, "firmware: " + names);
        return plan;
    }

    static FirmwareDownload forMember(Device device, int connectTimeoutMs, int readTimeoutMs, long deadlineNanos) {
        return new FirmwareDownload(device, connectTimeoutMs, readTimeoutMs, deadlineNanos);
    }

    boolean isStopped() {
        return stopped;
    }

    boolean isTimedOut() {
        return timedOut;
    }

    /**
     * Fetches and CRC-verifies one IPSW member into {@code dest} without touching
     * {@link #status} or {@code files/firmware/}. Compressed bytes are saved to
     * {@code dest + ".part"} so slow or interrupted transfers resume across attempts via HTTP
     * Range instead of restarting from byte 0. When {@code deadlineNanos != 0}, a watchdog
     * cancels active connections at expiry so blocking connects, metadata reads, and payload
     * reads are all bounded by the overall deadline.
     */
    void fetchMemberResumable(String memberName, File dest) throws IOException {
        final Object watchLock = new Object();
        final boolean[] watchDone = {false};
        Thread watchdog = null;
        if (deadlineNanos != 0) {
            watchdog = new Thread(() -> {
                boolean expired = false;
                synchronized (watchLock) {
                    while (!watchDone[0]) {
                        long remainingNanos = deadlineNanos - System.nanoTime();
                        if (remainingNanos <= 0) {
                            expired = true;
                            break;
                        }
                        long ms = remainingNanos / 1_000_000L;
                        int ns = (int) (remainingNanos % 1_000_000L);
                        try {
                            watchLock.wait(ms, ns);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                }
                if (expired) {
                    timedOut = true;
                    stop();
                }
            }, "idroid-member-deadline");
            watchdog.setDaemon(true);
            watchdog.start();
        }
        File part = new File(dest.getPath() + ".part");
        File inflated = new File(dest.getPath() + ".inflated");
        try {
            checkDeadline();
            if (stopped) throw new Stopped();
            Member m = plan(memberName).get(0);
            if (m.method == 8 && m.size > (256L << 20))
                throw new Failed("deflated member of " + m.size + " bytes", false);
            long have = part.isFile() ? part.length() : 0;
            if (have > m.compressedSize) {
                part.delete();
                have = 0;
            }
            if (have < m.compressedSize) {
                HttpURLConnection c = open(m.data + have, m.data + m.compressedSize - 1);
                try {
                    if (stopped) throw new Stopped();
                    checkDeadline();
                    try (InputStream raw = c.getInputStream();
                         FileOutputStream out = new FileOutputStream(part, have > 0)) {
                        byte[] buf = new byte[65536];
                        while (have < m.compressedSize) {
                            if (stopped) throw new Stopped();
                            checkDeadline();
                            int want = (int) Math.min(buf.length, m.compressedSize - have);
                            int n = raw.read(buf, 0, want);
                            if (n < 0) break;
                            if (stopped) throw new Stopped();
                            if (n > 0) {
                                out.write(buf, 0, n);
                                have += n;
                            }
                            checkDeadline();
                        }
                    }
                } finally {
                    untrack(c);
                }
                if (have != m.compressedSize)
                    throw new IOException(m.name + ": connection ended early (" + have + "/" + m.compressedSize + ")");
            }
            if (m.method == 8) {
                inflated.delete();
                long crc;
                try {
                    crc = inflateToFile(part, inflated, m.size);
                } catch (Failed e) {
                    part.delete();
                    throw e;
                }
                if (crc != m.crc) {
                    part.delete();
                    throw new Failed(m.name + ": wrong checksum", false);
                }
                if (dest.exists()) dest.delete();
                if (!inflated.renameTo(dest)) throw new IOException("cannot rename " + inflated);
                part.delete();
            } else {
                long crc = crc(part);
                if (crc != m.crc) {
                    part.delete();
                    throw new Failed(m.name + ": wrong checksum", false);
                }
                if (dest.exists()) dest.delete();
                if (!part.renameTo(dest)) throw new IOException("cannot rename " + part);
            }
        } catch (IOException | RuntimeException e) {
            inflated.delete();
            if (timedOut) throw new IOException("firmware download timed out", e);
            throw e;
        } finally {
            synchronized (watchLock) {
                watchDone[0] = true;
                watchLock.notifyAll();
            }
            if (watchdog != null) {
                try { watchdog.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
        }
    }

    // ---- the members ----

    void fetch(Member m) throws IOException {
        if (m.method == 8 && m.size > (256L << 20))
            throw new Failed("deflated member of " + m.size + " bytes", false);
        File part = part(context, m.name), whole = file(context, m.name), list = chunks(context, m.name);
        long size = m.compressedSize;
        // The share of it each connection takes: this build's, so that the count set now has
        // that many ranges to run at once — a member split in 32 MiB chunks never gave a 256
        // setting more than a hundred and something. A .part under way from a count that has
        // since changed is split again to fit the new one, keeping what it already has; one from
        // an earlier build has no note of its split, and is taken to be in 32 MiB chunks.
        long was = storedShare(context, m.name);
        long had = was != 0 ? was : (part.exists() && list.exists() ? CHUNK : 0);
        chunk = shareOf(size, connections());
        if (had != 0 && had != chunk && part.exists()) {
            resplit(context, m.name, size, had, chunk);
            Log.i(TAG, "firmware: " + m.name + ": split " + had + " -> " + chunk + " bytes a chunk");
        }
        if (was != chunk) {
            File note = share(context, m.name);
            File next = new File(note.getPath() + ".new");
            try (FileOutputStream o = new FileOutputStream(next)) {
                o.write(Long.toString(chunk).getBytes(StandardCharsets.US_ASCII));
                o.getFD().sync();
            }
            if (!next.renameTo(note)) throw new IOException("cannot rename " + next);
        }
        long[] got = chunksGot(context, m.name, size, chunk);
        long have = bytes(got);
        if (have == 0) {  // nothing of it, or not this member's
            part.delete();
            list.delete();
        }
        long free = Setup.freeStorage(context);
        if (!new File(Kernel.home(context), "setup-ignore-space").exists() && free < size - have + (256L << 20))
            throw new Failed("not enough free storage", true);
        if (have < size) {
            List<Integer> todo = new ArrayList<>();
            for (int i = 0; i < got.length; i++) if (got[i] < chunkSize(size, chunk, i)) todo.add(i);
            status.phase = Phase.DOWNLOADING;
            Log.i(TAG, "firmware: " + m.name + ": " + got.length + " chunks of " + chunk
                    + " bytes, " + Math.min(connections(), todo.size()) + " connections");
            if (!list.exists() || part.length() < size) {
                // Also replace a stale list before extending a short file: otherwise
                // a second interruption would count the new zero-filled tail as data.
                // A .part an earlier build wrote from its start, or none: the list says what of
                // it is there before the .part is made whole size (which ends what an earlier
                // build's .part says by its length). Written aside and renamed, so a list is
                // there whole or not at all.
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < got.length; i++)
                    if (got[i] == chunkSize(size, chunk, i)) b.append(i).append('\n');
                    else if (got[i] > 0) b.append(i).append('+').append(got[i]).append('\n');
                File next = new File(list.getPath() + ".new");
                try (FileOutputStream o = new FileOutputStream(next)) {
                    o.write(b.toString().getBytes(StandardCharsets.US_ASCII));
                    o.getFD().sync();
                }
                if (!next.renameTo(list)) throw new IOException("cannot rename " + next);
            }
            try (RandomAccessFile file = new RandomAccessFile(part, "rw");
                 FileOutputStream log = FirmwareChunkLog.append(list)) {
                if (file.length() != size) file.setLength(size);
                download(m, file.getChannel(), log, todo, got);
                // The one flush of the member: what the ranges wrote and what the list says of it.
                file.getChannel().force(false);
                log.flush();
                log.getFD().sync();
            }
        }
        status.phase = Phase.VERIFYING;
        if (m.method == 8) {
            File inflated = new File(part.getPath() + ".inflated");
            try {
                if (inflateToFile(part, inflated, m.size) != m.crc)
                    throw new Failed(m.name + ": wrong checksum", false);
            } catch (Failed corrupt) {
                // The list marks the compressed bytes complete. Retrying with it would
                // just inflate the same bad stream. Keep the other members and keep
                // this one too on pause or an I/O failure writing the output.
                inflated.delete();
                part.delete();
                list.delete();
                share(context, m.name).delete();
                status.done = have(context);
                throw corrupt;
            } catch (IOException e) {
                inflated.delete();
                throw e;
            }
            if (!inflated.renameTo(whole)) {
                inflated.delete();
                throw new Failed("cannot rename " + inflated, false);
            }
            part.delete();
            list.delete();
            share(context, m.name).delete();
            Log.i(TAG, "firmware: " + m.name + " downloaded");
            return;
        } else if (m.crc != NO_CRC && crc(part) != m.crc) {
            addDone(-part.length());
            part.delete();
            list.delete();
            share(context, m.name).delete();
            throw new IOException(m.name + ": wrong checksum, downloading it again");
        }
        if (!part.renameTo(whole)) throw new Failed("cannot rename " + part, false);
        list.delete();
        share(context, m.name).delete();
        Log.i(TAG, "firmware: " + m.name + " downloaded");
    }

    /**
     * The chunks `todo` of the member, `rangeConnections` at a time, each from where `got` says it
     * stopped, written where they go in `out`. What is on the storage is put on `log`: a chunk
     * once whole, or as far as it got when the download stops or fails. Returns when all are
     * there, or throws what ended the first that failed (the others are ended with it).
     */
    private void download(Member m, FileChannel out, FileOutputStream log, List<Integer> todo, long[] got)
            throws IOException {
        AtomicInteger next = new AtomicInteger();
        AtomicReference<IOException> failure = new AtomicReference<>();
        resplit = false;
        int count = connections();
        int n = Math.min(count, todo.size());
        Thread[] workers = new Thread[n];
        for (int w = 0; w < n; w++) {
            workers[w] = new Thread(null, () -> {
                // One heap buffer per worker, shared by its HTTP reads and positional writes.
                // Many ranges at once means many buffers: the widest setting keeps half as much
                // for each, which still fills a network's worth from a phone.
                ByteBuffer buf = ByteBuffer.allocate(count > 32 ? (64 << 10) : (128 << 10));
                try {
                    for (int k; (k = next.getAndIncrement()) < todo.size(); ) {
                        if (stopped) throw new Stopped();
                        if (resplit || failure.get() != null) return;
                        int i = todo.get(k);
                        // A connection that breaks is tried again here a few times, before the
                        // whole download stops and waits (run()).
                        for (int attempt = 1; ; attempt++) {
                            try {
                                fetchChunk(m, i, got, out, log, buf, failure);
                                break;
                            } catch (Stopped | Failed e) {
                                throw e;
                            } catch (IOException e) {
                                if (resplit) return;
                                if (attempt == 3 || failure.get() != null) throw e;
                                Log.w(TAG, "firmware chunk " + i + " of " + m.name + ": " + e + "; again");
                                // The wait ends early when the download stops or another chunk fails.
                                for (long until = System.nanoTime() + attempt * 1_000_000_000L;
                                     System.nanoTime() < until; ) {
                                    if (stopped) throw new Stopped();
                                    if (resplit || failure.get() != null) return;
                                    try {
                                        Thread.sleep(50);
                                    } catch (InterruptedException x) {
                                        throw new Stopped();
                                    }
                                }
                            }
                        }
                    }
                } catch (IOException e) {
                    if (failure.compareAndSet(null, e)) disconnectAll();
                } catch (RuntimeException e) {
                    if (failure.compareAndSet(null, new IOException(e))) disconnectAll();
                }
            }, "iDroid-firmware-" + w, 256 << 10);
            workers[w].start();
        }
        // The speed, as the workers go.
        long sampleAt = System.nanoTime(), sampleDone = status.done, reportAt = sampleAt;
        for (Thread t : workers) {
            while (t.isAlive()) {
                try {
                    t.join(1000);
                } catch (InterruptedException e) {
                    stop();
                }
                // A count changed while this member is under way: its ranges are ended here so
                // that it starts again at once, split the new way, rather than at its end.
                if (!resplit && !stopped && connections() != count) {
                    resplit = true;
                    disconnectAll();
                }
                long now = System.nanoTime();
                if (now - sampleAt >= 1_000_000_000L) {
                    double rate = (status.done - sampleDone) * 1e9 / (now - sampleAt);
                    status.speed = status.speed == 0 ? rate : 0.8 * status.speed + 0.2 * rate;
                    sampleAt = now;
                    sampleDone = status.done;
                    // Once every five seconds: what the count actually holds open and what it
                    // brings in, so a count that changes nothing can be seen in the log.
                    if (now - reportAt >= 5_000_000_000L) {
                        reportAt = now;
                        Log.i(TAG, "firmware: " + m.name + ": " + status.open + " open, "
                                + String.format(java.util.Locale.US, "%.1f MB/s", status.speed / 1048576)
                                + ", " + (status.done >> 20) + " MB done");
                    }
                }
            }
        }
        if (resplit && !stopped) {
            resplit = false;
            throw new Resplit();
        }
        if (stopped) throw new Stopped();
        IOException e = failure.get();
        if (e != null) throw e;
    }

    /**
     * Chunk `i` of the member from where `got` says it stopped, written at the same offsets in
     * `out`, and put on `log` and in `got`: whole, or as far as it got if it ends sooner.
     */
    private void fetchChunk(Member m, int i, long[] got, FileChannel out, FileOutputStream log, ByteBuffer buf,
                            AtomicReference<IOException> failure) throws IOException {
        long start = got[i];
        long from = i * chunk, to = Math.min(m.compressedSize, from + chunk), at = from + start;
        if (at >= to) return;
        // No request once the download has stopped or another chunk failed.
        if (stopped) throw new Stopped();
        if (failure.get() != null) return;
        Exception ended = null;  // what ended the fetch, if anything did
        try {
            HttpURLConnection c = open(m.data + at, m.data + to - 1);
            try (InputStream in = c.getInputStream()) {
                byte[] bytes = buf.array();
                for (int n; at < to && (n = in.read(bytes, 0, (int) Math.min(bytes.length, to - at))) > 0; ) {
                    if (stopped) throw new Stopped();
                    if (failure.get() != null) return;  // another chunk failed: this one goes on later
                    buf.clear();
                    buf.limit(n);
                    while (buf.hasRemaining()) at += out.write(buf, at);
                    addDone(n);
                }
            } finally {
                untrack(c);
            }
            if (stopped) throw new Stopped();
            if (failure.get() == null && at < to) throw new IOException("the connection ended early");
        } catch (IOException | RuntimeException e) {
            ended = e;
            throw e;
        } finally {
            // What got onto the storage, on the list. `got` follows the list only: a chunk whose
            // line could not be written is fetched again from where the list has it. A failure
            // here goes with what ended the fetch, if anything did; else it is the failure.
            if (at > from + start) {
                try {
                    // No force(false) per chunk: that flushed a whole .part - many gigabytes - once
                    // for each of the ranges, so at a high count every range ended by pushing the
                    // same file through the block layer again and the wait ate the gain. What is
                    // on the storage is made durable once at the end of the member (see fetch); a
                    // list line that does not survive then costs that member's checksum and its
                    // download again, which the record already tolerates.
                    String line = at == to ? i + "\n" : i + "+" + (at - from) + "\n";
                    synchronized (log) {
                        log.write(line.getBytes(StandardCharsets.US_ASCII));
                        log.flush();
                        if (++logRows % 32 == 0) log.getFD().sync();
                    }
                    got[i] = at - from;
                } catch (IOException e) {
                    if (ended == null) throw e;
                    ended.addSuppressed(e);
                }
            }
        }
    }

    private long crc(File f) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buf = new byte[4 << 20];
        try (InputStream in = new FileInputStream(f)) {
            for (int n; (n = in.read(buf)) > 0; ) {
                if (stopped) throw new Stopped();
                checkDeadline();
                crc.update(buf, 0, n);
            }
        }
        return crc.getValue();
    }

    private void checkDeadline() throws IOException {
        if (deadlineNanos != 0 && deadlineNanos - System.nanoTime() <= 0)
            throw new IOException("firmware download timed out");
    }

    private long inflateToFile(File src, File dst, long size) throws IOException {
        CRC32 crc = new CRC32();
        Inflater inf = new Inflater(true);
        long total = 0;
        byte[] buf = new byte[65536];
        try (InputStream in = new InflaterInputStream(new FileInputStream(src), inf, 65536);
             OutputStream out = new FileOutputStream(dst)) {
            for (int n; (n = in.read(buf)) > 0; ) {
                if (stopped) throw new Stopped();
                checkDeadline();
                total += n;
                if (total > size) throw new Failed("deflated member larger than expected", false);
                crc.update(buf, 0, n);
                out.write(buf, 0, n);
            }
        } catch (ZipException | EOFException e) {
            throw new Failed("bad deflated member", false);
        } finally {
            inf.end();
        }
        if (total != size) throw new Failed("short deflated member", false);
        return crc.getValue();
    }

    private static byte[] readAll(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return readAll(in);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) all.write(buf, 0, n);
        return all.toByteArray();
    }

    // ---- HTTP ----

    /** Bytes `from`..`from + count - 1` of the archive. */
    private byte[] get(long from, int count) throws IOException {
        if (from < 0 || count <= 0 || from > device.ipswSize - count)
            throw new Failed("bad archive range", false);
        HttpURLConnection c = open(from, from + count - 1);
        try (InputStream in = c.getInputStream()) {
            return FirmwareRange.metadata(in, count, deadlineNanos);
        } finally {
            untrack(c);
        }
    }

    /** A bounded range of the archive, `from` to `to` inclusive. */
    private HttpURLConnection open(long from, long to) throws IOException {
        if (stopped) throw new Stopped();
        if (from < 0 || to < from || to >= device.ipswSize)
            throw new Failed("bad archive range", false);
        // Started on Wi-Fi and now on mobile data: gigabytes of it are the user's to agree to
        // (pause and resume), so run() waits for the Wi-Fi.
        if (!anyNetwork && metered(context)) throw new Metered();
        long now = System.nanoTime();
        int connect = FirmwareRange.remainingTimeoutMs(connectTimeoutMs, deadlineNanos, now);
        int read = FirmwareRange.remainingTimeoutMs(readTimeoutMs, deadlineNanos, now);
        String rangeHeader = FirmwareRange.requestHeader(from, to);
        HttpURLConnection c = (HttpURLConnection) new URL(device.ipswUrl).openConnection();
        track(c);
        if (stopped) {  // stop() ran before the connection was in the set
            untrack(c);
            throw new Stopped();
        }
        c.setConnectTimeout(connect);
        c.setReadTimeout(read);
        c.setRequestProperty("Accept-Encoding", "identity");
        c.setRequestProperty("Range", rangeHeader);
        if (etag != null) c.setRequestProperty("If-Range", etag);
        int code = -1;
        try {
            code = c.getResponseCode();
            if (code == 200) throw new Failed("the firmware on Apple's server has changed", false);
            if (code == 404 || code == 410) throw new Failed("the firmware is no longer on Apple's server (" + code + ")", false);
            if (code == 416 && !FirmwareRange.unsatisfiedSameArchive(
                    FirmwareRange.singleContentRange(c.getHeaderFields()), device.ipswSize))
                throw new Failed("the firmware on Apple's server is not the expected one", false);
            if (code == 501)
                throw new Failed("HTTP 501: the server does not support this request. Try another network or a local IPSW.", false);
            if (code != 206) throw new IOException("HTTP " + code);
            Map<String, List<String>> headers = c.getHeaderFields();
            if (!FirmwareRange.sameArchive(FirmwareRange.singleContentRange(headers),
                    device.ipswSize, from, to))
                throw new Failed("the firmware on Apple's server is not the expected one", false);
            // The network may have changed while this connected.
            if (!anyNetwork && metered(context)) throw new Metered();
            if (etag == null) etag = FirmwareRange.strongETag(headers);
            return c;
        } catch (IOException e) {
            untrack(c);
            if (code == 501 && from < 0 && device.ipswSize >= -from)
                return open(device.ipswSize + from, device.ipswSize - 1);
            throw e;
        }
    }
}
