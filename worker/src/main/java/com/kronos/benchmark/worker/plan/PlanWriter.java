package com.kronos.benchmark.worker.plan;

import com.kronos.benchmark.core.builder.BusinessRequestBuilder;
import com.kronos.benchmark.core.builder.RequestUrl;
import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.json.JsonMappers;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import com.kronos.benchmark.core.model.operation.BenchmarkOperations;
import com.kronos.benchmark.core.model.operation.OperationInput;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.model.run.Workload;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Writes everything k6 needs into protected memory: settings, login headers of all users, and one complete request per
 * line. After this, nothing has to be calculated during the load.
 */
public final class PlanWriter {

    private static final JsonMapper JSON = JsonMappers.standard();

    private final ParticipantConfiguration configuration;
    private final BenchmarkOperations operations;
    private final List<String> blockedRanges;
    private final Path directory;

    /**
     * @param blockedRanges addresses to which k6 must never connect, see {@code TargetPolicy}
     * @param directory     folder in protected memory
     */
    public PlanWriter(ParticipantConfiguration configuration, BenchmarkOperations operations,
            List<String> blockedRanges, Path directory) {
        this.configuration = configuration;
        this.operations = operations;
        this.blockedRanges = blockedRanges;
        this.directory = directory;
    }

    /** Returns the size of the plan in bytes. */
    public long write(RunSpec spec, Workload workload, SeededBatch batch, List<PlannedOperation> plan) {
        // Before anything is written, so that a refused configuration leaves no login data behind.
        Map<String, BusinessRequestBuilder> builders = builders(batch);
        try {
            Files.createDirectories(directory);
            write("settings.json", writer -> JSON.writeValue(writer, settings(workload, spec.limits())));
            write("users.txt", writer -> {
                for (SeededUser user : batch.users()) {
                    writer.write(JSON.writeValueAsString(user.headers()));
                    writer.write('\n');
                }
            });
            write("plan.txt", writer -> writePlan(writer, builders, spec, spec.batchId(workload), batch, plan));
            return Files.size(directory.resolve("plan.txt"));
        } catch (IOException e) {
            throw new KronosException("The plan cannot be written to " + directory
                    + ". It may be too large for the memory of the container", e);
        }
    }

    private Map<String, BusinessRequestBuilder> builders(SeededBatch batch) {
        Map<String, BusinessRequestBuilder> builders = new HashMap<>();
        for (BenchmarkOperation type : operations.all()) {
            BusinessRequestBuilder builder = new BusinessRequestBuilder(configuration.operations().get(type));
            builder.refuseLoginHeaders(batch.users());
            builders.put(type.id(), builder);
        }
        return builders;
    }

    private void writePlan(BufferedWriter writer, Map<String, BusinessRequestBuilder> builders, RunSpec spec,
            String batchId, SeededBatch batch, List<PlannedOperation> plan) throws IOException {
        VariableContext context =
                new VariableContext(spec.runId(), batchId, batch.booking(), configuration.money());
        for (PlannedOperation operation : plan) {
            context.user(batch.users().get(operation.user())).operation(operation.uuid());
            if (operation.type().uses(OperationInput.SPACE)) {
                context.space(batch.spaces().get(operation.space()));
            }
            if (operation.type().uses(OperationInput.AMOUNT)) {
                context.deposit(operation.amountMinor());
            }
            PreparedRequest request = builders.get(operation.type().id()).build(context);
            ArrayNode line = JsonNodeFactory.instance.arrayNode()
                    .add(operation.type().id())
                    .add(operation.user())
                    .add(request.path())
                    .add(request.body());
            if (!request.headers().isEmpty()) {
                line.add(JSON.<ObjectNode>valueToTree(request.headers()));
            }
            writer.write(JSON.writeValueAsString(line));
            writer.write('\n');
        }
    }

    private ObjectNode settings(Workload workload, Limits limits) {
        ObjectNode settings = JsonNodeFactory.instance.objectNode()
                .put("baseUrl", RequestUrl.of(configuration.application().baseUrl(), ""))
                .put("requestTimeoutMillis", limits.requestTimeoutMillis())
                .put("warmUpOperations", workload.warmUpOperations());
        settings.set("blockedRanges", JSON.valueToTree(blockedRanges));
        settings.set("workload", JSON.valueToTree(workload));
        ObjectNode apis = settings.putObject("operations");
        for (BenchmarkOperation type : operations.all()) {
            Operation operation = configuration.operations().get(type);
            ObjectNode node = apis.putObject(type.id()).put("method", operation.method());
            node.set("outcomes", JSON.valueToTree(operation.outcomes()));
            node.set("correlation", JSON.valueToTree(operation.correlation()));
        }
        return settings;
    }

    private interface Content {
        void writeTo(BufferedWriter writer) throws IOException;
    }

    private void write(String name, Content content) throws IOException {
        Path file = directory.resolve(name);
        Files.deleteIfExists(file);
        Files.createFile(file);
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(
                    file, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        }
        try (BufferedWriter writer = Files.newBufferedWriter(file)) {
            content.writeTo(writer);
        }
    }
}
