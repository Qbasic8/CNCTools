/*
    CNCTools integration, 2026

    This file is part of Universal Gcode Sender (UGS).

    UGS is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    UGS is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with UGS.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.willwinder.universalgcodesender.services;

/** Optional bridge between the pendant and platform probe module. */
public final class CncToolsProbeBridge {
    private static volatile Provider provider;

    private CncToolsProbeBridge() { }

    public interface Provider {
        Snapshot read();
        boolean probeCycleActive();
        void setZOffset(double value);
        java.util.Map<String, Object> readSettings();
        void updateSettings(java.util.Map<String, Object> values);
    }

    public record Snapshot(String units, double zOffset) { }

    public static void register(Provider value) {
        provider = java.util.Objects.requireNonNull(value);
    }

    public static Provider getProvider() {
        return provider;
    }
}
