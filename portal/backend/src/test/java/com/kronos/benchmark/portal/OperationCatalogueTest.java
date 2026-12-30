package com.kronos.benchmark.portal;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.OperationInput;
import com.kronos.benchmark.core.model.run.ParkingBenchmark;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The portal has its own catalogue of operations for texts and colours. It must not drift from the benchmark. */
class OperationCatalogueTest {

    private static final Path CATALOGUE = Path.of("..", "frontend", "src", "app", "shared", "models", "operations.ts");

    /** The values of a property in the list OPERATIONS, in the order of the file. */
    private static List<String> values(String property, String pattern) throws IOException {
        String source = Files.readString(CATALOGUE);
        int start = source.indexOf("export const OPERATIONS");
        String list = source.substring(start, source.indexOf("\n];", start));
        return Pattern.compile("(?m)^    " + property + ": (" + pattern + "),$").matcher(list).results()
                .map(match -> match.group(1).replace("'", "")).toList();
    }

    private static List<String> using(OperationInput input) {
        return ParkingBenchmark.OPERATIONS.all().stream().map(operation -> String.valueOf(operation.uses(input)))
                .toList();
    }

    @Test
    @DisplayName("the portal names the same operations in the same order, with the same values in their requests")
    void sameOperations() throws IOException {
        assertThat(values("name", "'\\w+'")).isEqualTo(
                ParkingBenchmark.OPERATIONS.all().stream().map(BenchmarkOperation::id).toList());
        assertThat(values("usesSpace", "true|false")).isEqualTo(using(OperationInput.SPACE));
        assertThat(values("usesAmount", "true|false")).isEqualTo(using(OperationInput.AMOUNT));
    }
}
