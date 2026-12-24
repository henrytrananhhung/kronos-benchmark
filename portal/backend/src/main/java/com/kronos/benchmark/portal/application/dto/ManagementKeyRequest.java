package com.kronos.benchmark.portal.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ManagementKeyRequest(@NotBlank @Size(max = 4096) String key) {

    @Override
    public String toString() {
        return "ManagementKeyRequest[key=hidden]";
    }
}
