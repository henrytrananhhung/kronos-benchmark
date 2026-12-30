package com.kronos.benchmark.portal.model.application;

import com.kronos.benchmark.core.mapper.LoadedConfiguration;

/**
 * An application whose benchmark can start now.
 *
 * @param owner of the application, who will also own the run. Null when it is not known
 */
public record ReadyApplication(LoadedConfiguration configuration, String owner) {
}
