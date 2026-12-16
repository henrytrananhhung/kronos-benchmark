package com.kronos.benchmark.core.builder;

import com.kronos.benchmark.core.model.configuration.MoneySettings;
import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.core.money.MoneyConverter;
import com.kronos.benchmark.core.resolver.TemplateResolver;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The variables of one business request. Login headers are not variables on purpose: a template must not be able to
 * copy them into another place.
 */
public final class VariableContext {

    private final MoneyConverter money;
    private final ObjectNode root = JsonNodeFactory.instance.objectNode();

    public VariableContext(String runId, String batchId, Booking booking, MoneySettings settings) {
        this.money = new MoneyConverter(settings);
        root.putObject("batch").put("id", batchId).put("runId", runId);
        root.putObject("booking").put("date", booking.date().toString());
        root.putObject("money").put("currency", settings.currency());
    }

    public VariableContext user(SeededUser user) {
        root.putObject("user").put("userId", user.userId()).set("data", user.data());
        return this;
    }

    public VariableContext operation(UUID uuid) {
        root.putObject("operation").put("uuid", uuid.toString());
        return this;
    }

    public VariableContext space(SeededSpace space) {
        ObjectNode node = root.putObject("space").put("number", space.number());
        node.set("spaceId", space.spaceId());
        node.set("data", space.data());
        return this;
    }

    public VariableContext deposit(long amountMinor) {
        root.putObject("deposit")
                .put("amount", money.fromMinor(amountMinor))
                .put("amountMinor", amountMinor)
                .put("amountText", money.toText(amountMinor));
        return this;
    }

    /** The value that {@code {{name}}} stands for. */
    public JsonNode value(String name) {
        return TemplateResolver.resolve(JsonNodeFactory.instance.stringNode("{{" + name + "}}"), root);
    }

    JsonNode variables() {
        return root;
    }
}
