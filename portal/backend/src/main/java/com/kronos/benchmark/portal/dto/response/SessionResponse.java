package com.kronos.benchmark.portal.dto.response;

import com.kronos.benchmark.portal.config.PortalProperties.AuthMode;

/**
 * @param email the signed-in Google account; {@code local} without login
 * @param mode  {@code LOCAL} or {@code IAP}
 */
public record SessionResponse(String email, boolean admin, AuthMode mode) {
}
