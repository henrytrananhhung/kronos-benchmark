package com.kronos.benchmark.portal.dto.integration;

import com.kronos.benchmark.portal.model.DemoMode;
import java.util.Arrays;
import java.util.List;

/**
 * @param available whether the portal can create the demos with their key
 * @param modes     the demos to choose from
 */
public record DemoResponse(boolean available, List<Mode> modes) {

    /**
     * @param id           the application ID of this demo
     * @param startCommand how to start its mock, or null when it always runs. The portal cannot see whether it runs
     */
    public record Mode(DemoMode mode, String id, String startCommand) {
    }

    public static DemoResponse of(boolean available) {
        return new DemoResponse(available, Arrays.stream(DemoMode.values())
                .map(mode -> new Mode(mode, mode.id(), mode.startCommand())).toList());
    }
}
