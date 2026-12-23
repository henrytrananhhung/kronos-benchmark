package com.kronos.benchmark.worker.load;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Reads the record file that k6 wrote, one JSON list per line. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RecordReader {

    private static final int FIELDS = 9;

    /** The content of the record file. */
    public record Content(Long measuredStartMillis, List<OperationRecord> records, int unreadableLines) {
    }

    public static Content read(Path file) {
        List<OperationRecord> records = new ArrayList<>();
        Long start = null;
        int unreadable = 0;
        if (!Files.exists(file)) {
            return new Content(null, records, 0);
        }
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                JsonNode fields = parse(line);
                if (fields != null && fields.size() == 2 && fields.get(0).asString("").equals("START")) {
                    start = fields.get(1).asLong();
                } else if (fields != null && fields.size() == FIELDS) {
                    records.add(toRecord(fields));
                } else {
                    unreadable++;
                }
            }
        } catch (IOException e) {
            throw new KronosException("The records of k6 cannot be read", e);
        }
        return new Content(start, records, unreadable);
    }

    private static JsonNode parse(String line) {
        try {
            return JsonMappers.standard().readTree(line);
        } catch (JacksonException e) {
            return null;
        }
    }

    private static OperationRecord toRecord(JsonNode fields) {
        return new OperationRecord(
                fields.get(0).intValue(),
                fields.get(1).longValue(),
                fields.get(2).longValue(),
                fields.get(3).intValue(),
                Outcome.valueOf(fields.get(4).stringValue()),
                fields.get(5).isNull() ? null : RejectionReason.valueOf(fields.get(5).stringValue()),
                fields.get(6).doubleValue(),
                fields.get(7).isNull() ? null : fields.get(7).stringValue(),
                fields.get(8).intValue());
    }
}
