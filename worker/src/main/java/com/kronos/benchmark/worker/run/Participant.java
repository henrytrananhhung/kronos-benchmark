package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.validator.TargetPolicy;
import com.kronos.benchmark.worker.client.BoardReader;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.client.ParticipantHttp;
import com.kronos.benchmark.worker.config.ManagementKey;

/** One application with the clients for talking to it. Its address is checked before anything is sent. */
record Participant(ParticipantConfiguration configuration, ManagementClient management, BoardReader board) {

    static Participant connect(ParticipantConfiguration configuration, ManagementKey key, boolean allowPrivate) {
        String baseUrl = configuration.application().baseUrl();
        new TargetPolicy(allowPrivate).check(baseUrl);
        ParticipantHttp http = new ParticipantHttp(baseUrl);
        return new Participant(configuration, new ManagementClient(http, configuration, key),
                new BoardReader(http, configuration));
    }
}
