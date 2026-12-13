
/*
    CNCTools integration, 2026

    This file is part of Universal Gcode Sender (UGS).
    Licensed under the GNU General Public License,
    version 3 or any later version.
*/
package com.willwinder.universalgcodesender.pendantui.v1.resources;

import com.willwinder.universalgcodesender.GrblController;
import com.willwinder.universalgcodesender.listeners.ControllerState;
import com.willwinder.universalgcodesender.model.BackendAPI;
import com.willwinder.universalgcodesender.model.Position;
import com.willwinder.universalgcodesender.model.UnitUtils.Units;
import com.willwinder.universalgcodesender.services.LookupService;
import com.willwinder.universalgcodesender.services.SendProgressService;
import com.willwinder.universalgcodesender.services.CncToolsProbeBridge;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import javax.swing.SwingUtilities;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.logging.Logger;

@Path("/cnctools/machine")
@Produces(MediaType.APPLICATION_JSON)
public class CncToolsMachineResource {

    private static final String VERSION = "0.4.0";

    private static final Logger LOG =
            Logger.getLogger(
                    CncToolsMachineResource.class.getName());

    @Inject
    private BackendAPI backend;

    @Context
    private HttpServletRequest request;

    @GET
    @Path("/capabilities")
    public Response capabilities(
            @HeaderParam("X-CNCTools-Token") String token) {

        if (!authorized(token)) {
            return error(403,
                    "Local authenticated requests only");
        }

        return Response.ok(Map.of(
                "version", VERSION,
                "readOnly", true,
                "machineMotion", false,
                "controllerCommandsIssued", false,
                "dataSource", "UGS_CACHED_STATE",
                "endpoints", List.of(
                        "status",
                        "position",
                        "limits",
                        "firmware",
                        "program"
                )
        )).build();
    }

    @GET
    @Path("/status")
    public Response status(
            @HeaderParam("X-CNCTools-Token") String token)
            throws Exception {

        if (!authorized(token)) {
            return error(403,
                    "Local authenticated requests only");
        }

        return execute(this::buildStatus);
    }

    @GET
    @Path("/position")
    public Response position(
            @HeaderParam("X-CNCTools-Token") String token)
            throws Exception {

        if (!authorized(token)) {
            return error(403,
                    "Local authenticated requests only");
        }

        return execute(this::buildPosition);
    }

    @GET
    @Path("/limits")
    public Response limits(
            @HeaderParam("X-CNCTools-Token") String token)
            throws Exception {

        if (!authorized(token)) {
            return error(403,
                    "Local authenticated requests only");
        }

        return execute(this::buildLimits);
    }

    @GET
    @Path("/firmware")
    public Response firmware(
            @HeaderParam("X-CNCTools-Token") String token)
            throws Exception {

        if (!authorized(token)) {
            return error(403,
                    "Local authenticated requests only");
        }

        return execute(this::buildFirmware);
    }

    @GET
    @Path("/program")
    public Response program(
            @HeaderParam("X-CNCTools-Token") String token)
            throws Exception {

        if (!authorized(token)) {
            return error(403,
                    "Local authenticated requests only");
        }

        return execute(this::buildProgram);
    }

    private Map<String, Object> buildStatus() {

        var result = new LinkedHashMap<String, Object>();

        result.put("version", VERSION);
        result.put("snapshotUtc", Instant.now().toString());
        result.put("dataSource", "UGS_CACHED_STATE");

        boolean connected = backend.isConnected();

        var controller = connected
                ? backend.getController()
                : null;

        var status = controller != null
                ? controller.getControllerStatus()
                : null;

        var provider = CncToolsProbeBridge.getProvider();

        result.put("connected", connected);
        result.put("controllerState",
                enumName(backend.getControllerState()));

        result.put("communicatorState",
                enumName(backend.getControlState()));

        result.put("streaming", backend.isSendingFile());
        result.put("paused", backend.isPaused());

        result.put("probeCycleActive",
                provider == null
                        ? null
                        : provider.probeCycleActive());

        result.put("pendingCommands", null);
        result.put("alarm", null);
        result.put("feedRate", null);
        result.put("feedRateUnits", null);
        result.put("spindleSpeed", null);
        result.put("pins", null);

        if (controller != null) {

            var communicator = controller.getCommunicator();

            if (communicator != null) {

                boolean pending =
                        communicator.areActiveCommands()
                        || communicator.hasCommandsAwaitingResponse()
                        || controller.getActiveCommand().isPresent();

                result.put("pendingCommands", pending);
            }

            var state = backend.getControllerState();

            result.put("alarm", state == null
                    ? null
                    : state == ControllerState.ALARM);
        }

        if (status != null
                && status.getState() != null
                && status.getState() != ControllerState.DISCONNECTED
                && status.getState() != ControllerState.UNKNOWN) {

            result.put("feedRate",
                    finite(status.getFeedSpeed()));

            result.put("feedRateUnits",
                    enumName(status.getFeedSpeedUnits()));

            result.put("spindleSpeed",
                    finite(status.getSpindleSpeed()));

            var pins = status.getEnabledPins();

            if (pins != null) {

                var pinData =
                        new LinkedHashMap<String, Object>();

                pinData.put("probe", pins.probe());
                pinData.put("xLimit", pins.x());
                pinData.put("yLimit", pins.y());
                pinData.put("zLimit", pins.z());
                pinData.put("door", pins.door());
                pinData.put("hold", pins.hold());
                pinData.put("softReset", pins.softReset());
                pinData.put("cycleStart", pins.cycleStart());
                pinData.put("eStop", pins.eStop());

                result.put("pins", pinData);
            }
        }

        result.put("position", buildPosition());
        result.put("limits", buildLimits());
        result.put("firmware", buildFirmware());
        result.put("program", buildProgram());

        return result;
    }

    private Map<String, Object> buildPosition() {

        var result = new LinkedHashMap<String, Object>();

        Units preferredUnits =
                backend.getSettings().getPreferredUnits();

        result.put("units", enumName(preferredUnits));
        result.put("controllerReportingUnits", null);
        result.put("gcodeUnits", null);
        result.put("activeCoordinateSystem", null);

        result.put("machine", null);
        result.put("work", null);
        result.put("effectiveWorkOffset", null);

        result.put("positionAvailable", false);
        result.put("physicalReferenceVerified", false);

        if (!backend.isConnected()) {
            return result;
        }

        var controller = backend.getController();

        if (controller == null) {
            return result;
        }

        var firmware = controller.getFirmwareSettings();

        if (firmware != null) {
            result.put("controllerReportingUnits",
                    enumName(firmware.getReportingUnits()));
        }

        var gcodeState = backend.getGcodeState();

        if (gcodeState != null) {

            result.put("gcodeUnits",
                    enumName(gcodeState.getUnits()));

            result.put("activeCoordinateSystem",
                    enumName(gcodeState.offset));
        }

        var status = controller.getControllerStatus();

        if (status == null
                || status.getState() == null
                || status.getState() == ControllerState.DISCONNECTED
                || status.getState() == ControllerState.UNKNOWN) {

            return result;
        }

        var machine = coordinates(
                status.getMachineCoord(),
                preferredUnits);

        var work = coordinates(
                status.getWorkCoord(),
                preferredUnits);

        var offset = coordinates(
                status.getWorkCoordinateOffset(),
                preferredUnits);

        result.put("machine", machine);
        result.put("work", work);
        result.put("effectiveWorkOffset", offset);

        result.put("positionAvailable",
                completeXYZ(machine) && completeXYZ(work));

        return result;
    }

    private Map<String, Object> buildLimits() {

        var result = new LinkedHashMap<String, Object>();

        result.put("units", "MM");
        result.put("maxTravelX", null);
        result.put("maxTravelY", null);
        result.put("maxTravelZ", null);
        result.put("softLimitsEnabled", null);
        result.put("hardLimitsEnabled", null);
        result.put("homingEnabled", null);
        result.put("homingDirectionMask", null);
        result.put("available", false);

        if (!backend.isConnected()) {
            return result;
        }

        var controller = backend.getController();

        if (!(controller instanceof GrblController)) {
            return result;
        }

        var firmware = controller.getFirmwareSettings();

        if (firmware == null) {
            return result;
        }

        var settings = new LinkedHashMap<String, String>();

        for (var setting : firmware.getAllSettings()) {
            settings.put(
                    setting.getKey(),
                    setting.getValue());
        }

        Double x = parseNumber(settings.get("$130"));
        Double y = parseNumber(settings.get("$131"));
        Double z = parseNumber(settings.get("$132"));

        result.put("maxTravelX", x);
        result.put("maxTravelY", y);
        result.put("maxTravelZ", z);

        result.put("softLimitsEnabled",
                parseBoolean(settings.get("$20")));

        result.put("hardLimitsEnabled",
                parseBoolean(settings.get("$21")));

        result.put("homingEnabled",
                parseBoolean(settings.get("$22")));

        result.put("homingDirectionMask",
                parseNumber(settings.get("$23")));

        result.put("available",
                x != null && x > 0
                && y != null && y > 0
                && z != null && z > 0);

        return result;
    }

    private Map<String, Object> buildFirmware() {

        var result = new LinkedHashMap<String, Object>();

        result.put("available", false);
        result.put("firmwareVersion", null);
        result.put("controllerType", null);
        result.put("reportingUnits", null);
        result.put("settings", null);

        if (!backend.isConnected()) {
            return result;
        }

        var controller = backend.getController();

        if (controller == null) {
            return result;
        }

        result.put("controllerType",
                controller.getClass().getSimpleName());

        result.put("firmwareVersion",
                controller.getFirmwareVersion());

        var firmware = controller.getFirmwareSettings();

        if (firmware != null) {

            result.put("reportingUnits",
                    enumName(firmware.getReportingUnits()));

            var settings =
                    new LinkedHashMap<String, String>();

            for (var setting : firmware.getAllSettings()) {

                settings.put(
                        setting.getKey(),
                        setting.getValue());
            }

            result.put("settings", settings);
            result.put("available", !settings.isEmpty());
        }

        return result;
    }

    private Map<String, Object> buildProgram() {

        var result = new LinkedHashMap<String, Object>();

        var file = backend.getGcodeFile();

        result.put("loaded", file != null);
        result.put("fileName",
                file != null ? file.getName() : null);

        result.put("streaming", backend.isSendingFile());
        result.put("paused", backend.isPaused());
        result.put("bounds", null);
        result.put("progress", null);

        if (file == null) {
            return result;
        }

        var stats = backend.getGcodeStats();

        if (stats != null) {

            Units units =
                    backend.getSettings().getPreferredUnits();

            var bounds =
                    new LinkedHashMap<String, Object>();

            bounds.put("units", enumName(units));
            bounds.put("min",
                    coordinates(stats.getMin(), units));

            bounds.put("max",
                    coordinates(stats.getMax(), units));

            bounds.put("commandCount",
                    stats.getCommandCount());

            result.put("bounds", bounds);
        }

        SendProgressService progress =
                LookupService.lookup(SendProgressService.class);

        if (progress != null) {

            int total = progress.getNumRows();
            int completed = progress.getNumCompletedRows();

            var progressData =
                    new LinkedHashMap<String, Object>();

            progressData.put("totalRows", total);
            progressData.put("completedRows", completed);

            progressData.put("remainingRows",
                    progress.getNumRemainingRows());

            progressData.put("percent",
                    total > 0
                            ? Math.max(0.0,
                                Math.min(100.0,
                                    completed * 100.0 / total))
                            : null);

            progressData.put("durationMs",
                    progress.getDuration());

            progressData.put("remainingDurationMs",
                    progress.getRemainingDuration());

            result.put("progress", progressData);
        }

        return result;
    }

    private static Map<String, Object> coordinates(
            Position position, Units units) {

        if (position == null
                || units == null
                || units == Units.UNKNOWN
                || position.getUnits() == null
                || position.getUnits() == Units.UNKNOWN) {

            return null;
        }

        Position converted =
                position.getPositionIn(units);

        var result = new LinkedHashMap<String, Object>();

        result.put("x", finite(converted.getX()));
        result.put("y", finite(converted.getY()));
        result.put("z", finite(converted.getZ()));

        return result;
    }

    private static boolean completeXYZ(
            Map<String, Object> coordinates) {

        return coordinates != null
                && coordinates.get("x") != null
                && coordinates.get("y") != null
                && coordinates.get("z") != null;
    }

    private static Double finite(Double value) {

        return value != null && Double.isFinite(value)
                ? value
                : null;
    }

    private static Double parseNumber(String value) {

        if (value == null) {
            return null;
        }

        try {
            return finite(Double.parseDouble(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Boolean parseBoolean(String value) {

        if ("1".equals(value)) {
            return true;
        }

        if ("0".equals(value)) {
            return false;
        }

        return null;
    }

    private static String enumName(Enum<?> value) {

        return value != null ? value.name() : null;
    }

    private boolean authorized(String token) {

        String expected =
                System.getenv("CNCTOOLS_API_TOKEN");

        if (expected == null
                || expected.isBlank()
                || token == null
                || request == null) {

            return false;
        }

        try {

            return InetAddress
                    .getByName(request.getRemoteAddr())
                    .isLoopbackAddress()

                    && MessageDigest.isEqual(
                            expected.getBytes(
                                    StandardCharsets.UTF_8),
                            token.getBytes(
                                    StandardCharsets.UTF_8));

        } catch (Exception ex) {
            return false;
        }
    }

    private Response execute(
            Callable<Map<String, Object>> action)
            throws Exception {

        try {

            return onEdt(() -> {

                boolean connectedBefore =
                        backend.isConnected();

                var controllerBefore =
                        backend.getController();

                var data = action.call();

                if (connectedBefore != backend.isConnected()
                        || controllerBefore
                            != backend.getController()) {

                    return error(409,
                            "Connection changed during snapshot");
                }

                return Response.ok(data).build();
            });

        } catch (Exception ex) {

            LOG.warning(
                    "CNCTools machine snapshot failed: " + ex);

            return error(503,
                    "Machine information temporarily unavailable");
        }
    }

    private static Response error(
            int status, String message) {

        return Response.status(status)
                .entity(Map.of("error", message))
                .build();
    }

    private static <T> T onEdt(Callable<T> action)
            throws Exception {

        if (SwingUtilities.isEventDispatchThread()) {
            return action.call();
        }

        FutureTask<T> task = new FutureTask<>(action);

        SwingUtilities.invokeAndWait(task);

        return task.get();
    }
}
