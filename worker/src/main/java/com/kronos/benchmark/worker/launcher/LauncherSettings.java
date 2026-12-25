package com.kronos.benchmark.worker.launcher;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.worker.monitoring.IapPolicy;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Where the launcher finds Kronos. {@code deploy.sh launcher} sets all of it. The names become parts of addresses, so each
 * has to have its form.
 *
 * @param audience the launcher's own name at Identity-Aware Proxy, which every token has to carry
 * @param machine  the VM, {@code projects/<project>/zones/<zone>/instances/<name>}
 * @param group    the instance group with the VM, {@code projects/<project>/zones/<zone>/instanceGroups/<name>}
 * @param backend  the portal behind the load balancer, {@code projects/<project>/global/backendServices/<name>}
 * @param access   the portal's IAP policy, which lists the people with access
 * @param portal   the address of the portal, without a slash at the end
 */
record LauncherSettings(String audience, String machine, String group, String backend, String access, String portal) {

    private static final String PROJECT = "projects/[a-z0-9.:-]+/";
    private static final String NAME = "/[a-z0-9-]+";

    static LauncherSettings from(Map<String, String> variables) {
        return new LauncherSettings(
                read(variables, "KRONOS_IAP_AUDIENCE",
                        Pattern.compile("/projects/[0-9]+/locations" + NAME + "/services" + NAME)),
                read(variables, "KRONOS_LAUNCHER_VM", Pattern.compile(PROJECT + "zones" + NAME + "/instances" + NAME)),
                read(variables, "KRONOS_LAUNCHER_GROUP",
                        Pattern.compile(PROJECT + "zones" + NAME + "/instanceGroups" + NAME)),
                read(variables, "KRONOS_LAUNCHER_BACKEND", Pattern.compile(PROJECT + "global/backendServices" + NAME)),
                read(variables, "KRONOS_IAP_RESOURCE", IapPolicy.RESOURCE),
                read(variables, "KRONOS_PORTAL_URL", Pattern.compile("https://[A-Za-z0-9.-]+(:[0-9]+)?")));
    }

    private static String read(Map<String, String> variables, String name, Pattern form) {
        String value = variables.getOrDefault(name, "").trim();
        if (!form.matcher(value).matches()) {
            throw new KronosException(name + " is missing or does not have the expected form");
        }
        return value;
    }
}
