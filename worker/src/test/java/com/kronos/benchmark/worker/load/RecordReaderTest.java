package com.kronos.benchmark.worker.load;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.Outcome;
import com.kronos.benchmark.core.model.operation.RejectionReason;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordReaderTest {

    @TempDir
    private Path directory;

    @Test
    @DisplayName("records and the measured start are read, and a half line is counted instead of hiding the rest")
    void read() throws IOException {
        Path file = Files.writeString(directory.resolve("records.txt"), """
                ["START",5000]
                [0,5001,5009,201,"SUCCESS",null,7.25,"r-1",0]
                [1,5002,5004,409,"REJECTED","SPACE_TAKEN",1.5,null,1409]
                [2,5003,35003,0,"UNKNOWN",null,30000,null,1050]
                [3,50""");

        RecordReader.Content content = RecordReader.read(file);

        assertThat(content.measuredStartMillis()).isEqualTo(5_000);
        assertThat(content.unreadableLines()).isEqualTo(1);
        assertThat(content.records()).containsExactly(
                new OperationRecord(0, 5001, 5009, 201, Outcome.SUCCESS, null, 7.25, "r-1", 0),
                new OperationRecord(1, 5002, 5004, 409, Outcome.REJECTED, RejectionReason.SPACE_TAKEN, 1.5, null, 1409),
                new OperationRecord(2, 5003, 35003, 0, Outcome.UNKNOWN, null, 30000, null, 1050));
    }

    @Test
    @DisplayName("no file means that nothing was sent")
    void noFile() {
        assertThat(RecordReader.read(directory.resolve("records.txt")))
                .isEqualTo(new RecordReader.Content(null, List.of(), 0));
    }
}
