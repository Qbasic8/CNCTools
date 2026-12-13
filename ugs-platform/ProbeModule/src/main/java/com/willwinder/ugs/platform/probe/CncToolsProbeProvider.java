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
    public boolean probeCycleActive() {
        var service = org.openide.util.Lookup.getDefault().lookup(ProbeService.class);
        if (service == null) throw new IllegalStateException("Probe service unavailable");
        return service.probeCycleActive();
    }

    @Override
    public void setZOffset(double value) {
        ProbeSettings.setzOffset(value);
    }

    @Override
    public java.util.Map<String, Object> readSettings() {
        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("units", ProbeSettings.getSettingsUnits().name());
        result.put("zOffset", ProbeSettings.getzOffset());
        result.put("zDistance", ProbeSettings.getzDistance());
        result.put("outsideXOffset", ProbeSettings.getOutsideXOffset());
        result.put("outsideYOffset", ProbeSettings.getOutsideYOffset());
        result.put("outsideXDistance", ProbeSettings.getOutsideXDistance());
        result.put("outsideYDistance", ProbeSettings.getOutsideYDistance());
        result.put("xyzXOffset", ProbeSettings.getXyzXOffset());
        result.put("xyzYOffset", ProbeSettings.getXyzYOffset());
        result.put("xyzZOffset", ProbeSettings.getXyzZOffset());
        result.put("xyzXDistance", ProbeSettings.getXyzXDistance());
        result.put("xyzYDistance", ProbeSettings.getXyzYDistance());
        result.put("xyzZDistance", ProbeSettings.getXyzZDistance());
        result.put("hcDiameter", ProbeSettings.getHcDiameter());
        result.put("settingsProbeDiameter", ProbeSettings.getSettingsProbeDiameter());
        result.put("settingsFastFindRate", ProbeSettings.getSettingsFastFindRate());
        result.put("settingsSlowMeasureRate", ProbeSettings.getSettingsSlowMeasureRate());
        result.put("settingsRetractAmount", ProbeSettings.getSettingsRetractAmount());
        result.put("settingsDelayAfterRetract", ProbeSettings.getSettingsDelayAfterRetract());
        result.put("settingsWorkCoordinateSystem", ProbeSettings.getSettingsWorkCoordinate().name());
        result.put("settingsCompensateForSoftLimits", ProbeSettings.getCompensateForSoftLimits());
        return result;
    }

    @Override
    public void updateSettings(java.util.Map<String, Object> values) {
        values.forEach((key, value) -> {
            switch (key) {
                case "zOffset" -> ProbeSettings.setzOffset(((Number) value).doubleValue());
                case "zDistance" -> ProbeSettings.setzDistance(((Number) value).doubleValue());
                case "outsideXOffset" -> ProbeSettings.setOutsideXOffset(((Number) value).doubleValue());
                case "outsideYOffset" -> ProbeSettings.setOutsideYOffset(((Number) value).doubleValue());
                case "outsideXDistance" -> ProbeSettings.setOutsideXDistance(((Number) value).doubleValue());
                case "outsideYDistance" -> ProbeSettings.setOutsideYDistance(((Number) value).doubleValue());
                case "xyzXOffset" -> ProbeSettings.setXyzXOffset(((Number) value).doubleValue());
                case "xyzYOffset" -> ProbeSettings.setXyzYOffset(((Number) value).doubleValue());
                case "xyzZOffset" -> ProbeSettings.setXyzZOffset(((Number) value).doubleValue());
                case "xyzXDistance" -> ProbeSettings.setXyzXDistance(((Number) value).doubleValue());
                case "xyzYDistance" -> ProbeSettings.setXyzYDistance(((Number) value).doubleValue());
                case "xyzZDistance" -> ProbeSettings.setXyzZDistance(((Number) value).doubleValue());
                case "hcDiameter" -> ProbeSettings.setHcDiameter(((Number) value).doubleValue());
                case "settingsProbeDiameter" -> ProbeSettings.setSettingsProbeDiameter(((Number) value).doubleValue());
                case "settingsFastFindRate" -> ProbeSettings.setSettingsFastFindRate(((Number) value).doubleValue());
                case "settingsSlowMeasureRate" -> ProbeSettings.setSettingsSlowMeasureRate(((Number) value).doubleValue());
                case "settingsRetractAmount" -> ProbeSettings.setSettingsRetractAmount(((Number) value).doubleValue());
                case "settingsDelayAfterRetract" -> ProbeSettings.setSettingsDelayAfterRetract(((Number) value).doubleValue());
                case "settingsWorkCoordinateSystem" -> ProbeSettings.setSettingsWorkCoordinate(
                        com.willwinder.universalgcodesender.model.WorkCoordinateSystem.valueOf((String) value));
                case "settingsCompensateForSoftLimits" -> ProbeSettings.setCompensateForSoftLimits((Boolean) value);
                default -> throw new IllegalArgumentException("Unknown setting: " + key);
            }
        });
    }
}
