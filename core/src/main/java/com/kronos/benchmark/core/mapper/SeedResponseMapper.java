package com.kronos.benchmark.core.mapper;

import com.kronos.benchmark.core.exception.SeedResponseException;
import com.kronos.benchmark.core.model.configuration.ParticipantConfiguration;
import com.kronos.benchmark.core.model.configuration.SeedConfiguration;
import com.kronos.benchmark.core.model.seed.Booking;
import com.kronos.benchmark.core.model.seed.SeedPage;
import com.kronos.benchmark.core.model.seed.SeededSpace;
import com.kronos.benchmark.core.model.seed.SeededUser;
import com.kronos.benchmark.core.money.MoneyConverter;
import com.kronos.benchmark.core.resolver.JsonFields;
import com.kronos.benchmark.core.validator.ContractSchema;
import com.kronos.benchmark.core.validator.HeaderRules;
import com.kronos.benchmark.core.validator.ValidationIssue;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns a seed answer into the normalized Kronos form. A custom answer is first rewritten into the standard format,
 * so both formats go through the same checks. Error messages name fields, never values, because answers hold login data.
 */
public final class SeedResponseMapper {

    private final SeedConfiguration.Response mapping;
    private final MoneyConverter money;
    private final boolean login;

    public SeedResponseMapper(ParticipantConfiguration configuration) {
        this.mapping = configuration.seed() == null ? null : configuration.seed().response();
        this.money = new MoneyConverter(configuration.money());
        this.login = configuration.needsLogin();
    }

    /**
     * Maps one answer.
     *
     * @param batchId the requested batch. A custom format does not have to repeat it
     */
    public SeedPage map(JsonNode answer, String batchId) {
        JsonNode standard = mapping == null ? answer : toStandard(answer, batchId);
        List<ValidationIssue> issues = ContractSchema.SEED_RESPONSE.validate(standard);
        if (!issues.isEmpty()) {
            ValidationIssue first = issues.getFirst();
            String more = issues.size() > 1 ? " (and " + (issues.size() - 1) + " more)" : "";
            throw new SeedResponseException(
                    "The seed answer breaks the contract at " + first.location() + ": " + first.message() + more);
        }
        if (!standard.path("batchId").asString().equals(batchId)) {
            throw new SeedResponseException("The seed answer belongs to another batch");
        }
        return toPage(standard);
    }

    private JsonNode toStandard(JsonNode answer, String batchId) {
        ObjectNode standard = JsonNodeFactory.instance.objectNode().put("batchId", batchId);
        if (mapping.credentialsExpireAt() != null) {
            standard.set("credentialsExpireAt", read(answer, mapping.credentialsExpireAt(), "credentialsExpireAt"));
        }
        ObjectNode booking = standard.putObject("booking");
        booking.set("open", read(answer, mapping.booking().open(), "booking/open"));
        booking.set("date", read(answer, mapping.booking().date(), "booking/date"));
        booking.set("price", read(answer, mapping.booking().price(), "booking/price"));

        ArrayNode spaces = standard.putArray("spaces");
        for (JsonNode item : items(answer, mapping.spaces().items(), "spaces")) {
            ObjectNode space = spaces.addObject();
            space.set("spaceId", read(item, mapping.spaces().spaceId(), "spaces/spaceId"));
            space.set("number", read(item, mapping.spaces().number(), "spaces/number"));
            mapData(item, mapping.spaces().data(), space.putObject("data"), "spaces/data/");
        }
        ArrayNode users = standard.putArray("users");
        for (JsonNode item : items(answer, mapping.users().items(), "users")) {
            ObjectNode user = users.addObject();
            user.set("userId", read(item, mapping.users().userId(), "users/userId"));
            ObjectNode headers = user.putObject("headers");
            mapping.users().headers().forEach((name, source) -> headers.put(
                    name, source.prefix() + read(item, source.path(), "users/headers/" + name).asString()));
            mapData(item, mapping.users().data(), user.putObject("data"), "users/data/");
        }
        return standard;
    }

    private static void mapData(JsonNode item, Map<String, String> pointers, ObjectNode target, String name) {
        pointers.forEach((field, pointer) -> target.set(field, read(item, pointer, name + field)));
    }

    private static JsonNode items(JsonNode answer, String pointer, String name) {
        JsonNode items = read(answer, pointer, name + "/items");
        if (!items.isArray()) {
            throw new SeedResponseException(
                    "The seed mapping " + name + "/items points to \"" + pointer + "\", but that is not a list");
        }
        return items;
    }

    private static JsonNode read(JsonNode document, String pointer, String name) {
        JsonNode value = JsonFields.find(document, pointer);
        if (value == null || value.isNull()) {
            throw new SeedResponseException(
                    "The seed mapping " + name + " points to \"" + pointer + "\", but the answer has no such value");
        }
        return value;
    }

    private SeedPage toPage(JsonNode standard) {
        JsonNode booking = standard.path("booking");
        List<SeededSpace> spaces = new ArrayList<>();
        for (JsonNode space : standard.path("spaces")) {
            spaces.add(new SeededSpace(space.path("spaceId"), space.path("number").asInt(0), object(space.path("data"))));
        }
        List<SeededUser> users = new ArrayList<>();
        for (JsonNode user : standard.path("users")) {
            users.add(toUser(user));
        }
        JsonNode expiry = standard.path("credentialsExpireAt");
        if (login && expiry.isMissingNode()) {
            throw new SeedResponseException("The seed answer has no credentialsExpireAt. It is needed because the test "
                    + "users log in. If your business APIs need no login, say so in the configuration");
        }
        return new SeedPage(
                expiry.isMissingNode() ? null : instant(expiry.asString()),
                new Booking(
                        booking.path("open").asBoolean(),
                        date(booking.path("date").asString()),
                        money.toMinor(booking.path("price").decimalValue())),
                spaces,
                users);
    }

    private SeededUser toUser(JsonNode user) {
        String userId = user.path("userId").asString();
        Map<String, String> headers = new LinkedHashMap<>();
        if (!login) {
            // The business APIs need no login: Kronos sends no login header, also when the answer has some.
            ObjectNode data = object(user.path("data"));
            return new SeededUser(userId, headers, data, money.toMinor(data.path("initialBalance").decimalValue()));
        }
        if (user.path("headers").isEmpty()) {
            throw new SeedResponseException("User " + userId + " has no login header. If your business APIs need no "
                    + "login, say so in the configuration");
        }
        for (Map.Entry<String, JsonNode> header : user.path("headers").properties()) {
            String name = header.getKey();
            String value = header.getValue().asString();
            if (HeaderRules.isTechnical(name)) {
                throw new SeedResponseException("The login data of user " + userId + " sets the protected header " + name);
            }
            if (!HeaderRules.isValidValue(value)) {
                throw new SeedResponseException("The login header " + name + " of user " + userId
                        + " is empty or has characters that are not allowed");
            }
            headers.put(name, value);
        }
        ObjectNode data = object(user.path("data"));
        return new SeededUser(userId, headers, data, money.toMinor(data.path("initialBalance").decimalValue()));
    }

    private static ObjectNode object(JsonNode node) {
        return node instanceof ObjectNode object ? object : JsonNodeFactory.instance.objectNode();
    }

    private static Instant instant(String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeException e) {
            throw new SeedResponseException("credentialsExpireAt is not a valid time");
        }
    }

    private static LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException e) {
            throw new SeedResponseException("booking/date is not a valid date");
        }
    }
}
