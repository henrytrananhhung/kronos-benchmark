package com.kronos.benchmark.worker.run;

import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.validator.TargetPolicy;
import com.kronos.benchmark.worker.client.BoardReader;
import com.kronos.benchmark.worker.client.BusinessClient;
import com.kronos.benchmark.worker.client.GuardedLookup;
import com.kronos.benchmark.worker.client.ManagementClient;
import com.kronos.benchmark.worker.client.ParticipantHttp;
import com.kronos.benchmark.worker.config.KeySource;

/**
 * One application with the clients for talking to it. Its address is checked before anything is sent, and again
 * whenever its host name is looked up for a new connection.
 */
record Participant(ParticipantConfiguration configuration, TargetPolicy targets, ManagementClient management,
        BoardReader board, BusinessClient business) {

    static Participant connect(ParticipantConfiguration configuration, KeySource keys, TargetPolicy targets) {
        String baseUrl = configuration.application().baseUrl();
        // Checked first: a guarded lookup can only say that the host cannot be found, not why.
        targets.check(baseUrl);
        GuardedLookup.guard(baseUrl, targets);
        ParticipantHttp http = new ParticipantHttp(baseUrl);
        return new Participant(configuration, targets, new ManagementClient(http, configuration, keys),
                new BoardReader(http, configuration), new BusinessClient(http, configuration));
    }
}
