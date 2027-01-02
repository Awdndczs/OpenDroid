// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

/**
 * How many ranges of a firmware member are fetched at once. Apple's servers give one
 * connection only so much speed; a network where parallel range requests are throttled,
 * or a device that should not spend the battery on them, can choose fewer. The default is
 * 256, as many ranges as it will run: a firmware comes down in the time the network allows
 * rather than in the time six ranges allow. A phone with little memory, or a network that
 * throttles parallel requests, can choose fewer.
 */
final class FirmwareConnections {
    /** The preference key, in the app's panel preferences. */
    static final String KEY = "firmware-connections";
    static final int DEFAULT = 256;
    static final int[] CHOICES = {1, 2, 4, 6, 8, 16, 32, 64, 128, 256};

    private FirmwareConnections() { }

    /** The chosen value if supported, else the default (also for an unset or corrupt one). */
    static int sanitize(int value) {
        for (int choice : CHOICES) if (choice == value) return value;
        return DEFAULT;
    }
}
