package com.kronos.benchmark.portal.dto.application;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagementKeyRequest(@NotBlank @Size(max = 4096) String key) {

    @Override
    public String toString() {
        return "ManagementKeyRequest[key=hidden]";
    }
}
