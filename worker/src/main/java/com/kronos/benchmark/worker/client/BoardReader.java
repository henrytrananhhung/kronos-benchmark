package com.kronos.benchmark.worker.client;

import com.kronos.benchmark.core.builder.BusinessRequestBuilder;
import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.Board;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.core.resolver.JsonFields;
import com.kronos.benchmark.worker.exception.ParticipantException;
import com.kronos.benchmark.worker.model.BoardState;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Reads the parking board as a normal user, to compare it with the audit. */
public final class BoardReader {

    private final ParticipantHttp http;
    private final ParticipantConfiguration configuration;

    public BoardReader(ParticipantHttp http, ParticipantConfiguration configuration) {
        this.http = http;
        this.configuration = configuration;
    }

    public BoardState read(VariableContext context, SeededUser user) {
        Operation spaces = configuration.operations().get(ParkingBenchmark.READ_SPACES);
        PreparedRequest request =
                new BusinessRequestBuilder(spaces).build(context.user(user).operation(UUID.randomUUID()));
        Map<String, String> headers = new LinkedHashMap<>(request.headers());
        headers.putAll(user.headers());
        try {
            HttpResponse<String> response = http.send(request.method(), request.path(), headers, request.body());
            if (response.statusCode() / 100 != 2) {
                throw new ParticipantException("The parking board answered with HTTP " + response.statusCode());
            }
            return map(spaces.board(), JsonMappers.standard().readTree(response.body()));
        } catch (IOException e) {
            throw new ParticipantException("The parking board cannot be read (" + e.getClass().getSimpleName() + ")");
        } catch (JacksonException e) {
            throw new ParticipantException("The parking board answered with invalid JSON");
        }
    }

    static BoardState map(Board board, JsonNode answer) {
        JsonNode items = JsonFields.find(answer, board.items());
        if (items == null || !items.isArray()) {
            throw new ParticipantException(
                    "The board mapping /items points to \"" + board.items() + "\", but that is not a list");
        }
        Set<String> all = new HashSet<>();
        Set<String> reserved = new HashSet<>();
        for (JsonNode item : items) {
            JsonNode spaceId = JsonFields.find(item, board.spaceId());
            if (spaceId == null || !spaceId.isValueNode() || spaceId.isNull()) {
                throw new ParticipantException(
                        "The board mapping /spaceId points to \"" + board.spaceId() + "\", but there is no such value");
            }
            all.add(spaceId.asString());
            if (JsonFields.matchAll(item, board.reservedWhen())) {
                reserved.add(spaceId.asString());
            }
        }
        return new BoardState(all, reserved);
    }
}
