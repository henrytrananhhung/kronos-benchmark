package com.kronos.benchmark.worker.plan;

import com.kronos.benchmark.core.builder.BusinessRequestBuilder;
import com.kronos.benchmark.core.builder.VariableContext;
import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.mapper.JsonMappers;
import com.kronos.benchmark.core.model.configuration.Operation;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.operation.OperationType;
import com.kronos.benchmark.core.model.operation.PreparedRequest;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.worker.client.ParticipantHttp;
import com.kronos.benchmark.worker.model.Limits;
import com.kronos.benchmark.worker.model.RunSpec;
import com.kronos.benchmark.worker.model.SeededBatch;
import com.kronos.benchmark.worker.model.Workload;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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
    private final Path directory;

    /** @param directory folder in protected memory */
    public PlanWriter(ParticipantConfiguration configuration, Path directory) {
        this.configuration = configuration;
        this.directory = directory;
    }

    /** Returns the size of the plan in bytes. */
    public long write(RunSpec spec, Workload workload, SeededBatch batch, List<PlannedOperation> plan) {
        refuseLoginHeadersInTemplates(batch);
        try {
            Files.createDirectories(directory);
            write("settings.json", writer -> JSON.writeValue(writer, settings(workload, spec.limits())));
            write("users.txt", writer -> {
                for (SeededUser user : batch.users()) {
                    writer.write(JSON.writeValueAsString(user.headers()));
                    writer.write('\n');
                }
            });
            write("plan.txt", writer -> writePlan(writer, spec, spec.batchId(workload), batch, plan));
            return Files.size(directory.resolve("plan.txt"));
        } catch (IOException e) {
            throw new KronosException("The plan cannot be written to " + directory
                    + ". It may be too large for the memory of the container", e);
        }
    }

    /** With the standard seed format, the names of the login headers are known only now. */
    private void refuseLoginHeadersInTemplates(SeededBatch batch) {
        Set<String> login = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        batch.users().forEach(user -> login.addAll(user.headers().keySet()));
        for (OperationType type : OperationType.values()) {
            for (String name : configuration.operations().get(type).headers().keySet()) {
                if (login.contains(name)) {
                    throw new KronosException("The header " + name + " of operation " + type.configurationKey()
                            + " is also a login header from the seed answer. Remove it from the configuration");
                }
            }
        }
    }

    private void writePlan(BufferedWriter writer, RunSpec spec, String batchId, SeededBatch batch,
            List<PlannedOperation> plan) throws IOException {
        Map<OperationType, BusinessRequestBuilder> builders = new EnumMap<>(OperationType.class);
        for (OperationType type : OperationType.values()) {
            builders.put(type, new BusinessRequestBuilder(configuration.operations().get(type)));
        }
        VariableContext context =
                new VariableContext(spec.runId(), batchId, batch.booking(), configuration.money());
        for (PlannedOperation operation : plan) {
            context.user(batch.users().get(operation.user())).operation(operation.uuid());
            if (operation.type() == OperationType.RESERVE) {
                context.space(batch.spaces().get(operation.space()));
            } else if (operation.type() == OperationType.DEPOSIT) {
                context.deposit(operation.amountMinor());
            }
            PreparedRequest request = builders.get(operation.type()).build(context);
            ArrayNode line = JsonNodeFactory.instance.arrayNode()
                    .add(operation.type().configurationKey())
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
                .put("baseUrl", ParticipantHttp.withoutTrailingSlash(configuration.application().baseUrl()))
                .put("requestTimeoutMillis", limits.requestTimeoutMillis())
                .put("warmUpOperations", workload.warmUpOperations());
        settings.set("workload", JSON.valueToTree(workload));
        ObjectNode operations = settings.putObject("operations");
        for (OperationType type : OperationType.values()) {
            Operation operation = configuration.operations().get(type);
            ObjectNode node = operations.putObject(type.configurationKey()).put("method", operation.method());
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
