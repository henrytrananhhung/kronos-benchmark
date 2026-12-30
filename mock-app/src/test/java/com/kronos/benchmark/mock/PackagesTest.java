package com.kronos.benchmark.mock;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Technical layer first, and a large layer by feature: see "Packages" in docs/architecture.md. */
class PackagesTest {

    private static final String BASE = PackagesTest.class.getPackageName();
    private static final Path SOURCES = Path.of("src/main/java", BASE.replace('.', '/'));
    private static final Set<String> LAYERS = Set.of(
            "config", "controller", "dto", "exception", "mapper", "model", "repository", "security", "service");
    private static final Map<String, Set<String>> KINDS = Map.of(
            "RestController", Set.of("controller"),
            "Service", Set.of("service"),
            "Repository", Set.of("repository"),
            "Mapper", Set.of("mapper"));
    private static final Pattern KIND =
            Pattern.compile("^@(" + String.join("|", KINDS.keySet()) + ")\\b", Pattern.MULTILINE);
    /** A class of this module with its package, such as service.SeedService. */
    private static final Pattern USE = Pattern.compile(Pattern.quote(BASE) + "\\.([a-z.]+)\\.[A-Z]");

    @Test
    @DisplayName("every class is in a technical layer or a feature of it, and each kind of class in its own layer")
    void layers() throws IOException {
        sources().forEach((file, text) -> {
            if (file.getNameCount() == 1) {
                assertThat(file).hasToString("MockApplication.java");
                return;
            }
            assertThat(file.getNameCount()).as("layer, perhaps a feature, and class in %s", file).isBetween(2, 3);
            String layer = file.getName(0).toString();
            assertThat(LAYERS).as("layers, for %s", file).contains(layer);
            KIND.matcher(text).results().forEach(kind ->
                    assertThat(KINDS.get(kind.group(1))).as("layer of %s", file).contains(layer));
        });
    }

    @Test
    @DisplayName("no two packages use each other, directly or in a circle")
    void noCirclesOfPackages() throws IOException {
        assertThat(circles(uses())).isEmpty();
    }

    @Test
    @DisplayName("no two layers use each other, directly or in a circle")
    void noCirclesOfLayers() throws IOException {
        Map<String, Set<String>> layers = new TreeMap<>();
        uses().forEach((name, used) -> used.stream().map(PackagesTest::layer).filter(other -> !other.equals(layer(name)))
                .forEach(other -> layers.computeIfAbsent(layer(name), layer -> new TreeSet<>()).add(other)));
        assertThat(layers).isNotEmpty();
        assertThat(circles(layers)).isEmpty();
    }

    @Test
    @DisplayName("controllers and their endpoint methods are public")
    void publicEndpoints() {
        // Without its own rule, the scanner leaves out controllers whose profile is not active.
        var scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(MetadataReader type) {
                return type.getAnnotationMetadata().hasAnnotation(RestController.class.getName());
            }
        };
        List<Class<?>> controllers = scanner.findCandidateComponents(BASE).stream()
                .<Class<?>>map(found -> ClassUtils.resolveClassName(found.getBeanClassName(), null)).toList();
        assertThat(controllers).isNotEmpty().allMatch(type -> Modifier.isPublic(type.getModifiers()));

        List<Method> endpoints = controllers.stream().flatMap(type -> Stream.of(type.getDeclaredMethods()))
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)).toList();
        assertThat(endpoints).isNotEmpty().allMatch(method -> Modifier.isPublic(method.getModifiers()));
    }

    private static String layer(String name) {
        return name.split("\\.")[0];
    }

    /** What is left are the circles, and who uses them: whoever uses none of the others is in no circle. */
    private static Map<String, Set<String>> circles(Map<String, Set<String>> uses) {
        boolean fewer = true;
        while (fewer) {
            fewer = uses.values().removeIf(used -> Collections.disjoint(used, Set.copyOf(uses.keySet())));
        }
        return uses;
    }

    /** Every package with the packages that its classes use, such as "controller" with "service". */
    private static Map<String, Set<String>> uses() throws IOException {
        Map<String, Set<String>> uses = new TreeMap<>();
        sources().forEach((file, text) -> {
            if (file.getNameCount() > 1) {
                String own = file.getParent().toString().replace(file.getFileSystem().getSeparator(), ".");
                Set<String> used = uses.computeIfAbsent(own, name -> new TreeSet<>());
                USE.matcher(text).results().map(found -> found.group(1)).filter(name -> !name.equals(own)).forEach(used::add);
            }
        });
        return uses;
    }

    /** The source of every class, by its path below the package of this module. */
    private static Map<Path, String> sources() throws IOException {
        Map<Path, String> sources = new TreeMap<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".java")).toList()) {
                sources.put(SOURCES.relativize(file), Files.readString(file));
            }
        }
        assertThat(sources).isNotEmpty();
        return sources;
    }
}
