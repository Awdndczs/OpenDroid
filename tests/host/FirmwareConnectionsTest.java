// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import java.util.Arrays;

public final class FirmwareConnectionsTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        check(FirmwareConnections.DEFAULT == 6);
        check(Arrays.equals(FirmwareConnections.CHOICES, new int[] {1, 2, 4, 6, 8, 16, 32, 64, 128, 256}));
        for (int choice : FirmwareConnections.CHOICES) {
            check(FirmwareConnections.sanitize(choice) == choice);
        }
        for (int invalid : new int[] {Integer.MIN_VALUE, -1, 0, 3, 5, 7, 9, 12, 100, 255, 257, 512, Integer.MAX_VALUE}) {
            check(FirmwareConnections.sanitize(invalid) == FirmwareConnections.DEFAULT);
        }
        System.out.println("FirmwareConnectionsTest passed");
    }
}
