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
package com.willwinder.ugs.platform.probe;

import com.willwinder.universalgcodesender.services.CncToolsProbeBridge;
import org.openide.modules.OnStart;

/** Registers the existing probe preferences with the optional pendant bridge. */
@OnStart
public final class CncToolsProbeProvider implements Runnable, CncToolsProbeBridge.Provider {
    @Override
    public void run() {
        CncToolsProbeBridge.register(this);
    }

    @Override
    public CncToolsProbeBridge.Snapshot read() {
        return new CncToolsProbeBridge.Snapshot(
                ProbeSettings.getSettingsUnits().name(), ProbeSettings.getzOffset());
    }

    @Override
    public void setZOffset(double value) {
        ProbeSettings.setzOffset(value);
    }
}
