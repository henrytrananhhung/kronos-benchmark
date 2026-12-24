package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.monitoring.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/** Takes single sizes and limits out of an answer of Google. A value that is missing there is missing here. */
final class SettingReader {

    /** Everybody who reads a shared report sees these values, so nothing but a number or a short word passes. */
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z0-9_.-]{1,60}");

    private final List<Setting> settings = new ArrayList<>();

    SettingReader add(String id, String label, JsonNode value, String unit) {
        return add(id, label, value.isValueNode() && !value.isNull() ? value.asString() : null, unit);
    }

    SettingReader add(String id, String label, String value, String unit) {
        if (value != null && PLAIN.matcher(value).matches()) {
            settings.add(new Setting(id, label, value, unit));
        }
        return this;
    }

    List<Setting> list() {
        return List.copyOf(settings);
    }
}
