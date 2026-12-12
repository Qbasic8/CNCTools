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

@Path("/cnctools/probe/z-offset")
@Produces(MediaType.APPLICATION_JSON)
public class CncToolsProbeResource {
    private static final Logger LOG = Logger.getLogger(CncToolsProbeResource.class.getName());
    @Inject private BackendAPI backend;
    @Context private HttpServletRequest request;

    public record Update(String units, Double zOffset) { }

    @GET
    public Response read(@HeaderParam("X-CNCTools-Token") String token) throws Exception {
        if (!authorized(token)) return error(403, "Local authenticated requests only");
        return onEdt(() -> {
            var provider = CncToolsProbeBridge.getProvider();
            if (provider == null) return error(503, "Probe module not registered");
            return Response.ok(provider.read()).build();
        });
    }

    @PUT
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
            // First milestone: do not allow writes with a connected controller.
            if (backend.isConnected() || backend.getControllerState() != ControllerState.DISCONNECTED) {
                return error(409, "Disconnect the CNC before changing probe settings in this build");
            }
            var before = provider.read();
            if (!update.units().equals(before.units())
                    || !update.units().equals(backend.getSettings().getPreferredUnits().name())) {
                return error(409, "Units must match both UGS and the probe panel; open the probe panel first");
            }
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
