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
package com.willwinder.universalgcodesender.pendantui.v1.resources;

import com.willwinder.universalgcodesender.listeners.ControllerState;
import com.willwinder.universalgcodesender.model.BackendAPI;
import com.willwinder.universalgcodesender.model.CommunicatorState;
import com.willwinder.universalgcodesender.services.CncToolsProbeBridge;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import javax.swing.SwingUtilities;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.logging.Logger;

@Path("/cnctools/probe")
@Produces(MediaType.APPLICATION_JSON)
public class CncToolsProbeResource {
    private static final Logger LOG = Logger.getLogger(CncToolsProbeResource.class.getName());
    @Inject private BackendAPI backend;
    @Context private HttpServletRequest request;

    public record Update(String units, Double zOffset) { }

    @GET
    @Path("/z-offset")
    public Response read(@HeaderParam("X-CNCTools-Token") String token) throws Exception {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        return onEdt(() -> {
            var provider = CncToolsProbeBridge.getProvider();
            if (provider == null) return error(503, "Probe module not registered");
            return Response.ok(provider.read()).build();
        });
    }

    @PUT
    @Path("/z-offset")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response write(@HeaderParam("X-CNCTools-Token") String token, Update update) throws Exception {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        if (update == null || update.zOffset() == null || !Double.isFinite(update.zOffset())
                || !("MM".equals(update.units()) || "INCH".equals(update.units()))) {
            return error(400, "Supply finite zOffset and units MM or INCH");
        }
        return onEdt(() -> {
            var provider = CncToolsProbeBridge.getProvider();
            if (provider == null) return error(503, "Probe module not registered");
            var readiness = readiness();
            if (!Boolean.TRUE.equals(readiness.get("ready"))) return blocked(readiness);
            var before = provider.read();
            if (!update.units().equals(before.units())
                    || !update.units().equals(backend.getSettings().getPreferredUnits().name())) {
                return error(409, "Units must match both UGS and the probe panel; open the probe panel first");
            }
            readiness = readiness();
            if (!Boolean.TRUE.equals(readiness.get("ready"))) return blocked(readiness);
            provider.setZOffset(update.zOffset());
            var after = provider.read();
            if (!before.units().equals(after.units()) || Double.compare(after.zOffset(), update.zOffset()) != 0) {
                return error(500, "Readback differs; inspect probe settings before use");
            }
            LOG.info(() -> "CNCTools Z probe offset: " + before.zOffset() + " -> " + after.zOffset() + " " + after.units());
            return Response.ok(Map.of("units", after.units(), "zOffset", after.zOffset(),
                    "previousZOffset", before.zOffset(), "verified", true)).build();
        });
    }

    @GET
    @Path("/capabilities")
    public Response capabilities(@HeaderParam("X-CNCTools-Token") String token) {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        return Response.ok(Map.of("version", "0.3.0", "writeRequiresDisconnected", false,
                "readinessEndpoint", "/api/v1/cnctools/probe/readiness",
                "supportedUnits", java.util.List.of("MM", "INCH"),
                "settingsEndpoint", "/api/v1/cnctools/probe/settings",
                "legacyZOffsetEndpoint", true, "machineMotion", false)).build();
    }

    @GET
    @Path("/settings")
    public Response readSettings(@HeaderParam("X-CNCTools-Token") String token) throws Exception {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        return onEdt(() -> {
            var provider = CncToolsProbeBridge.getProvider();
            if (provider == null) return error(503, "Probe module not registered");
            return Response.ok(provider.readSettings()).build();
        });
    }

    @PUT
    @Path("/settings")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response writeSettings(@HeaderParam("X-CNCTools-Token") String token,
                                  Map<String, Object> update) throws Exception {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        if (update == null || update.size() < 2 || !(update.get("units") instanceof String units)
                || !(units.equals("MM") || units.equals("INCH"))) {
            return error(400, "Supply units MM or INCH and at least one setting");
        }
        return onEdt(() -> {
            var provider = CncToolsProbeBridge.getProvider();
            if (provider == null) return error(503, "Probe module not registered");
            var readiness = readiness();
            if (!Boolean.TRUE.equals(readiness.get("ready"))) return blocked(readiness);
            var before = provider.readSettings();
            if (!units.equals(before.get("units")) || !units.equals(backend.getSettings().getPreferredUnits().name())) {
                return error(409, "Units must match both UGS and the probe panel");
            }
            var changes = new java.util.LinkedHashMap<String, Object>();
            for (var entry : update.entrySet()) {
                String key = entry.getKey();
                Object value = entry.getValue();
                if (key.equals("units")) continue;
                if (!before.containsKey(key)) return error(400, "Unknown setting: " + key);
                if (before.get(key) instanceof Number) {
                    if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())) {
                        return error(400, "Expected finite number: " + key);
                    }
                    double n = number.doubleValue();
                    double min = switch (key) {
                        case "settingsProbeDiameter", "settingsDelayAfterRetract" -> 0.0;
                        case "settingsFastFindRate", "settingsSlowMeasureRate" -> 0.1;
                        case "settingsRetractAmount" -> 0.01;
                        case "hcDiameter" -> Double.MIN_VALUE;
                        default -> -Double.MAX_VALUE;
                    };
                    if (n < min || (key.endsWith("Distance") && n == 0.0)) {
                        return error(400, "Invalid value: " + key);
                    }
                    changes.put(key, n);
                } else if (key.equals("settingsWorkCoordinateSystem")) {
                    if (!(value instanceof String s) || !s.matches("G5[4-9]")) {
                        return error(400, "Probe work coordinate must be G54 through G59");
                    }
                    changes.put(key, value);
                } else if (key.equals("settingsCompensateForSoftLimits")) {
                    if (!(value instanceof Boolean)) return error(400, "Expected boolean: " + key);
                    changes.put(key, value);
                } else return error(400, "Unsupported setting: " + key);
            }
            var previous = new java.util.LinkedHashMap<String, Object>();
            changes.keySet().forEach(key -> previous.put(key, before.get(key)));
            readiness = readiness();
            if (!Boolean.TRUE.equals(readiness.get("ready"))) return blocked(readiness);
            try {
                provider.updateSettings(changes);
                var after = provider.readSettings();
                if (!units.equals(after.get("units")) || !changes.entrySet().stream()
                        .allMatch(e -> java.util.Objects.equals(e.getValue(), after.get(e.getKey())))) {
                    throw new IllegalStateException("Readback mismatch");
                }
                LOG.info(() -> "CNCTools probe preferences updated: previous=" + previous + ", requested=" + changes + ", units=" + units);
                return Response.ok(Map.of("verified", true, "previous", previous, "settings", after)).build();
            } catch (RuntimeException ex) {
                LOG.warning("CNCTools settings update failed: " + ex);
                try {
                    provider.updateSettings(previous);
                    var restored = provider.readSettings();
                    boolean rollbackVerified = previous.entrySet().stream()
                            .allMatch(e -> java.util.Objects.equals(e.getValue(), restored.get(e.getKey())));
                    return Response.status(500).entity(Map.of("error", "Update failed; inspect settings before use",
                            "rollbackVerified", rollbackVerified, "settings", restored)).build();
                } catch (RuntimeException rollbackFailure) {
                    LOG.warning("CNCTools rollback failed: " + rollbackFailure);
                    return error(500, "Update and rollback failed; inspect all settings before use");
                }
            }
        });
    }

    @GET
    @Path("/readiness")
    public Response readReadiness(@HeaderParam("X-CNCTools-Token") String token) throws Exception {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        return onEdt(() -> Response.ok(readiness()).build());
    }

    /** Snapshot of observed state, not an exclusive machine reservation. Never sends G-code. */
    private Map<String, Object> readiness() {
        var result = new java.util.LinkedHashMap<String, Object>();
        var reasons = new java.util.ArrayList<String>();
        try {
            var provider = CncToolsProbeBridge.getProvider();
            if (provider == null) reasons.add("PROBE_MODULE_UNAVAILABLE");
            else {
                boolean probing = provider.probeCycleActive();
                result.put("probeCycleActive", probing);
                if (probing) reasons.add("PROBE_CYCLE_ACTIVE");
                boolean unitsMatch = provider.read().units().equals(backend.getSettings().getPreferredUnits().name());
                result.put("unitsMatch", unitsMatch);
                if (!unitsMatch) reasons.add("UNITS_MISMATCH");
            }
            boolean connected = backend.isConnected();
            var state = backend.getControllerState();
            var commState = backend.getControlState();
            result.put("connected", connected);
            result.put("controllerState", state.name());
            result.put("communicatorState", commState.name());
            boolean streaming = backend.isSendingFile();
            boolean paused = backend.isPaused();
            result.put("streaming", streaming);
            result.put("paused", paused);
            if (streaming) reasons.add("STREAM_ACTIVE");
            if (paused) reasons.add("CONTROLLER_PAUSED");
            var interceptor = backend.getInterceptorService();
            if (interceptor == null || interceptor.isActive()) reasons.add("INTERCEPTOR_ACTIVE_OR_UNAVAILABLE");
            if (connected) {
                if (state != ControllerState.IDLE) reasons.add("CONTROLLER_NOT_IDLE");
                if (commState != CommunicatorState.COMM_IDLE) reasons.add("COMMUNICATOR_NOT_IDLE");
                var controller = backend.getController();
                if (controller == null || controller.getCommunicator() == null) {
                    reasons.add("CONTROLLER_UNAVAILABLE");
                } else {
                    var comm = controller.getCommunicator();
                    boolean pending = comm.areActiveCommands() || comm.hasCommandsAwaitingResponse()
                            || controller.getActiveCommand().isPresent();
                    result.put("pendingCommands", pending);
                    if (pending) reasons.add("PENDING_COMMANDS");
                    if (comm.isPaused() || Boolean.TRUE.equals(controller.isPaused())) reasons.add("COMMUNICATOR_PAUSED");
                    if (!Boolean.TRUE.equals(controller.isIdle())) reasons.add("CONTROLLER_INTERNAL_BUSY");
                }
            } else if (state != ControllerState.DISCONNECTED || commState != CommunicatorState.COMM_DISCONNECTED) {
                reasons.add("CONNECTION_TRANSITION");
            }
            if (connected != backend.isConnected() || state != backend.getControllerState()
                    || commState != backend.getControlState()) reasons.add("STATE_CHANGED");
        } catch (Exception ex) {
            LOG.warning("CNCTools readiness check failed: " + ex);
            reasons.add("STATE_UNAVAILABLE");
        }
        result.put("ready", reasons.isEmpty());
        result.put("reasons", reasons);
        return result;
    }

    private static Response blocked(Map<String, Object> readiness) {
        return Response.status(409).entity(Map.of("error", "Probe settings write blocked", "readiness", readiness)).build();
    }

    private boolean authorized(String token) {
        String expected = System.getenv("CNCTOOLS_API_TOKEN");
        if (expected == null || expected.isBlank() || token == null || request == null) return false;
        try {
            return InetAddress.getByName(request.getRemoteAddr()).isLoopbackAddress()
                    && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private static Response error(int status, String message) {
        return Response.status(status).entity(Map.of("error", message)).build();
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) return action.call();
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}
