package com.kronos.benchmark.portal.service.integration;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.databind.JsonNode;

/** The section "Troubleshooting" of the guide in the portal as Markdown, written from the file that the page shows. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class TroubleshootingGuide {

    private static final String INTRODUCTION = """
            # Troubleshooting

            The messages of Kronos with their likely cause, the same as under "Troubleshooting" in the guide of the portal. You
            find a message in the progress of a run, in the result of a trial, or under "Problems" in the report. N, M and X
            stand for the numbers and names of your run. "Case" and "step" are words of the setup in the portal: a case is a
            response rule of the configuration.

            What to write into your own logs, and how to find a single request again:
            [integration guide, section 9](integration-guide.md#9-when-something-fails).
            """;

    static String markdown(JsonNode source) {
        StringBuilder text = new StringBuilder(INTRODUCTION);
        text.append("\n## Where to look: Kronos or your own logs\n\n");
        table(text, source.path("places"),
                List.of("What failed", "Kronos shows", "Only your own logs show"), List.of("what", "kronos", "logs"));
        text.append("\n## What the HTTP status of an error says\n\nFor answers that fit no case of your setup.\n\n");
        table(text, source.path("statuses"), List.of("HTTP status", "What to look at"), List.of("status", "hint"));
        for (JsonNode group : source.path("groups")) {
            text.append("\n## ").append(group.path("title").asString())
                    .append("\n\n").append(group.path("when").asString()).append("\n\n");
            table(text, group.path("entries"),
                    List.of("Message", "Likely cause", "What to do"), List.of("message", "cause", "action"));
        }
        return text.toString();
    }

    private static void table(StringBuilder text, JsonNode rows, List<String> headings, List<String> fields) {
        text.append(row(headings.stream())).append("|").append("---|".repeat(headings.size())).append("\n");
        rows.forEach(entry -> text.append(row(fields.stream().map(field -> entry.path(field).asString()))));
    }

    private static String row(Stream<String> cells) {
        return cells.map(cell -> cell.replace("|", "\\|")).collect(Collectors.joining(" | ", "| ", " |\n"));
    }
}
