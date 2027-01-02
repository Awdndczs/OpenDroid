package dev.idroid.panel;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/**
 * What the app asks for at its welcome page, all at once and before a system is there.
 *
 * <p>Each of these is used the moment a system is running — the location for the guest's Wi-Fi
 * name and its neighbours, notifications for the download and the boot, the local network and the
 * nearby Wi-Fi devices for the guest's own network, Bluetooth for a paired keyboard or headset,
 * the camera and the microphone for their links — and asking for them mid-boot puts a system
 * dialog over a screen the guest is drawing. Asking here, on the page that has nothing to cover,
 * is the one place the question is not in the way.
 */
final class StartPermissions {

    /** The activity's code for the whole list. */
    static final int REQUEST = 23;

    private static final String PREFS = "panel";
    /** The list has been put up once. A refusal is the user's answer, not a reason to ask again. */
    private static final String ASKED = "start-permissions-asked";

    private StartPermissions() {}

    /** Whether the list has been asked for already; the guide's door is where it happens. */
    static boolean asked(Context c) {
        return prefs(c).getBoolean(ASKED, false);
    }

    static void markAsked(Context c) {
        prefs(c).edit().putBoolean(ASKED, true).apply();
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The permissions of the list the app does not hold yet, in the order it wants them asked. */
    static String[] wanted(Context c) {
        List<String> l = new ArrayList<>();
        add(c, l, Manifest.permission.ACCESS_FINE_LOCATION);
        add(c, l, Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33) add(c, l, Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT >= 36) add(c, l, "android.permission.ACCESS_LOCAL_NETWORK");
        if (Build.VERSION.SDK_INT >= 33) add(c, l, "android.permission.NEARBY_WIFI_DEVICES");
        if (Build.VERSION.SDK_INT >= 31) {
            add(c, l, Manifest.permission.BLUETOOTH_SCAN);
            add(c, l, Manifest.permission.BLUETOOTH_CONNECT);
            add(c, l, Manifest.permission.BLUETOOTH_ADVERTISE);
        }
        add(c, l, Manifest.permission.CAMERA);
        add(c, l, Manifest.permission.RECORD_AUDIO);
        add(c, l, Manifest.permission.READ_PHONE_STATE);
        return l.toArray(new String[0]);
    }

    /** Asks for the ones the app does not hold; returns whether there was anything to ask. */
    static boolean ask(Activity a) {
        String[] wanted = wanted(a);
        if (wanted.length == 0) return false;
        a.requestPermissions(wanted, REQUEST);
        return true;
    }

    private static void add(Context c, List<String> l, String permission) {
        if (c.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) l.add(permission);
    }
}
