package com.kronos.benchmark.portal.access.dto;

import com.kronos.benchmark.portal.common.config.PortalProperties.AuthMode;

/**
 * @param email the signed-in Google account; {@code local} without login
 * @param mode  {@code LOCAL} or {@code IAP}
 */
public record SessionResponse(String email, boolean admin, AuthMode mode) {
}
