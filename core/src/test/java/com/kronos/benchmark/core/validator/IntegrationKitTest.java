package com.kronos.benchmark.core.validator;

import static org.assertj.core.api.Assertions.assertThat;

import com.kronos.benchmark.core.mapper.JsonMappers;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Checks the built kronos-integration-kit.zip, the kit that a participant's Claude Code reads. */
class IntegrationKitTest {

    private static final String TOP = "kronos-integration-kit/";
    private static final Set<String> OWN_TEXTS =
            Set.of("CLAUDE.md", "README.md", "VALIDATION.md", "MISSING-CAPABILITIES.md");
    private static final List<String> DOCS = List.of("integration-guide.md", "workloads.md");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)]\\(([^)\\s]+)\\)");

    private static Path root;
    private static Map<String, byte[]> kit;

    @BeforeAll
    static void readKit() throws IOException {
        root = Path.of(System.getProperty("kronos.root"));
        kit = new TreeMap<>();
        try (ZipFile zip = new ZipFile(System.getProperty("kronos.integration-kit"))) {
            for (ZipEntry entry : zip.stream().filter(entry -> !entry.isDirectory()).toList()) {
                assertThat(entry.getName()).startsWith(TOP);
                try (InputStream stream = zip.getInputStream(entry)) {
                    kit.put(entry.getName().substring(TOP.length()), stream.readAllBytes());
                }
            }
        }
    }

    @Test
    void holdsTheKitTextsTheContractAndTheTwoGuidesAndNothingElse() throws IOException {
        Set<String> expected = new TreeSet<>(OWN_TEXTS);
        expected.add("VERSION");
        expected.add("contract/README.md");
        for (String folder : List.of("openapi", "examples")) {
            expected.addAll(filesIn(root.resolve("contract"), folder));
        }
        expected.add("contract/schemas/participant-configuration.schema.json");
        expected.add("contract/schemas/management-api.schema.json");
        DOCS.forEach(doc -> expected.add("docs/" + doc));

        assertThat(kit.keySet()).containsExactlyInAnyOrderElementsOf(expected);
        assertThat(kit.keySet()).noneMatch(name -> name.contains("run-files") || name.contains(".env")
                || name.endsWith("kronos-configuration.json") || name.endsWith("kronos-findings.md"));
    }

    @Test
    void copiesTheContractAndTheKitTextsUnchanged() throws IOException {
        for (String name : kit.keySet()) {
            if (name.startsWith("contract/")) {
                assertThat(kit.get(name)).as(name).isEqualTo(Files.readAllBytes(root.resolve(name)));
            } else if (OWN_TEXTS.contains(name)) {
                assertThat(kit.get(name)).as(name).isEqualTo(Files.readAllBytes(root.resolve("integration-kit/" + name)));
            }
        }
    }

    @Test
    void changesTheGuidesOnlyWhereALinkLeavesTheKit() throws IOException {
        for (String doc : DOCS) {
            String original = Files.readString(root.resolve("docs/" + doc));
            String copied = text("docs/" + doc);
            assertThat(withoutLinks(copied)).as(doc).isEqualTo(withoutLinks(original));
        }
    }

    @Test
    void everyLinkInTheKitLeadsToAFileOrHeadingOfTheKit() {
        List<String> broken = new ArrayList<>();
        kit.keySet().stream().filter(name -> name.endsWith(".md"))
                .forEach(name -> broken.addAll(brokenLinks(name, other -> kit.containsKey(other) ? text(other) : null)));
        assertThat(broken).isEmpty();
    }

    @Test
    void findsALinkToAFileOutsideTheKitAndAMissingHeading() {
        Map<String, String> texts = Map.of(
                "docs/workloads.md", "See [cloud](cloud-requirements.md), [guide](integration-guide.md#1-what-it-needs), "
                        + "[here](#no-such-heading), [contract](../contract/examples) and [site](https://example.com).",
                "docs/integration-guide.md", "# Guide\n\n## 1. What it needs\n");
        assertThat(brokenLinks("docs/workloads.md", texts::get))
                .containsExactly("docs/workloads.md -> cloud-requirements.md", "docs/workloads.md -> #no-such-heading");
    }

    @Test
    void everyExampleConfigurationPassesTheValidatorAndIsOfferedToClaude() {
        ConfigurationValidator validator = new ConfigurationValidator();
        List<String> examples = kit.keySet().stream()
                .filter(name -> name.matches("contract/examples/[^/]+\\.json")).toList();
        assertThat(examples).hasSizeGreaterThanOrEqualTo(8);
        for (String example : examples) {
            assertThat(validator.validate(JsonMappers.standard().readTree(text(example)))).as(example).isEmpty();
            assertThat(text("CLAUDE.md")).as(example).contains("](" + example + ")");
        }
    }

    @Test
    void namesTheCommitOfItsSources() {
        assertThat(text("VERSION")).containsPattern("Sources: commit [0-9a-f]{7,} \\d{4}-\\d{2}-\\d{2}");
    }

    /** Links whose file is not in the kit, or whose heading is not in that file. Web links are not followed. */
    private static List<String> brokenLinks(String file, Function<String, String> read) {
        List<String> broken = new ArrayList<>();
        Matcher matcher = LINK.matcher(read.apply(file));
        while (matcher.find()) {
            String target = matcher.group(2);
            if (target.contains("://") || target.startsWith("mailto:")) {
                continue;
            }
            int hash = target.indexOf('#');
            String path = hash < 0 ? target : target.substring(0, hash);
            String resolved = path.isEmpty() ? file : normalize(parentOf(file) + path);
            String linked = read.apply(resolved);
            boolean folder = linked == null && kit.keySet().stream().anyMatch(name -> name.startsWith(resolved + "/"));
            boolean found = hash < 0 ? linked != null || folder
                    : linked != null && headings(linked).contains(target.substring(hash + 1));
            if (!found) {
                broken.add(file + " -> " + target);
            }
        }
        return broken;
    }

    /** The anchors that GitHub and most Markdown viewers give to headings. */
    private static Set<String> headings(String text) {
        Set<String> anchors = new TreeSet<>();
        text.lines().filter(line -> line.startsWith("#")).forEach(line -> anchors.add(
                line.replaceFirst("^#+\\s*", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 _-]", "").replace(' ', '-')));
        return anchors;
    }

    private static String parentOf(String file) {
        return file.contains("/") ? file.substring(0, file.lastIndexOf('/') + 1) : "";
    }

    private static String normalize(String path) {
        List<String> parts = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.equals("..") && !parts.isEmpty()) {
                parts.removeLast();
            } else if (!part.equals(".") && !part.isEmpty()) {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }

    private static String withoutLinks(String text) {
        return LINK.matcher(text).replaceAll("$1");
    }

    private static String text(String name) {
        return new String(kit.get(name), StandardCharsets.UTF_8);
    }

    private static List<String> filesIn(Path base, String folder) throws IOException {
        try (Stream<Path> files = Files.walk(base.resolve(folder))) {
            return files.filter(Files::isRegularFile)
                    .map(file -> "contract/" + base.relativize(file).toString().replace('\\', '/')).toList();
        }
    }
}
