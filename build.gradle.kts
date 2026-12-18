plugins {
    base
    alias(libs.plugins.spring.boot) apply false
}

// The participant kit: its own texts in integration-kit/, plus the contract and two guides copied unchanged.
// Links that lead out of the kit become plain text. IntegrationKitTest in core checks the result.
val kitName = "kronos-integration-kit"
val kitDocs = listOf("integration-guide.md", "workloads.md")
val kitSources = listOf("integration-kit", "contract/README.md", "contract/openapi", "contract/schemas", "contract/examples")
    .plus(kitDocs.map { "docs/$it" })
val kitCommit = providers.exec {
    commandLine(listOf("git", "log", "-1", "--format=%h %cs", "--") + kitSources + "build.gradle.kts")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }
val kitChanged = providers.exec {
    commandLine(listOf("git", "status", "--porcelain", "--") + kitSources + "build.gradle.kts")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.isNotBlank() }

val integrationKitVersion = tasks.register("integrationKitVersion") {
    val file = layout.buildDirectory.file("integration-kit/VERSION")
    val commit = kitCommit
    val changed = kitChanged
    inputs.property("commit", commit)
    inputs.property("changed", changed)
    outputs.file(file)
    doLast {
        file.get().asFile.writeText(
            "Kronos Integration Kit\n" +
                "Configuration specVersion: 1\n" +
                "Sources: commit ${commit.get()}" + (if (changed.get()) ", with uncommitted changes" else "") + "\n")
    }
}

tasks.register<Zip>("integrationKit") {
    group = "distribution"
    description = "Packs the kit that a participant's Claude Code reads to write a Kronos configuration."
    archiveFileName = "$kitName.zip"
    destinationDirectory = layout.buildDirectory.dir("distributions")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    val inKit = Regex("^(contract/(README\\.md|openapi/.*|examples/.*|schemas/(participant-configuration|management-api)\\.schema\\.json)|docs/(" +
        kitDocs.joinToString("|") { Regex.escape(it) } + ")|contract(/(openapi|schemas|examples(/[a-z-]+)?))?)$")
    val link = Regex("\\[([^\\]]+)]\\(([^)\\s]+)\\)")
    into(kitName) {
        from("integration-kit")
        from(integrationKitVersion)
        into("contract") {
            from("contract") {
                include("README.md", "openapi/**", "examples/**")
                include("schemas/participant-configuration.schema.json", "schemas/management-api.schema.json")
            }
        }
        into("docs") {
            from("docs") { include(kitDocs) }
            filter { line ->
                link.replace(line) { match ->
                    val target = match.groupValues[2]
                    val file = target.substringBefore('#')
                    val local = file.isNotEmpty() && !target.contains("://") && !target.startsWith("mailto:")
                    val path = if (local) java.io.File("docs/$file").normalize().invariantSeparatorsPath else ""
                    if (!local || inKit.matches(path)) match.value
                    else match.groupValues[1]
                }
            }
        }
    }
}

// Settings shared by every Java module. Module dependencies stay in the module's own build file.
subprojects {
    group = "com.kronos.benchmark"
    version = "0.1.0"

    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion = JavaLanguageVersion.of(21)
            }
        }

        dependencies {
            val bom = platform(rootProject.libs.spring.boot.bom)
            "implementation"(bom)
            "testImplementation"(rootProject.libs.junit.jupiter)
            "testImplementation"(rootProject.libs.assertj.core)
            "testRuntimeOnly"(rootProject.libs.junit.platform.launcher)
        }

        tasks.withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
            // "processing" warns about annotations without a processor; "serial" about exceptions without a version ID.
            options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial", "-Werror", "-parameters"))
        }

        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
            testLogging {
                events("failed", "skipped")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }

        // Archives are identical for identical sources.
        tasks.withType<AbstractArchiveTask>().configureEach {
            isPreserveFileTimestamps = false
            isReproducibleFileOrder = true
        }

        dependencyLocking {
            lockAllConfigurations()
            lockMode = LockMode.STRICT
        }

        tasks.register("resolveAndLockAll") {
            group = "help"
            description = "Writes lock files. Run with --write-locks after changing a dependency."
            notCompatibleWithConfigurationCache("Resolves every configuration at execution time")
            doFirst {
                require(gradle.startParameter.isWriteDependencyLocks) { "Run this task with --write-locks" }
            }
            doLast {
                configurations.filter { it.isCanBeResolved }.forEach { it.resolve() }
            }
        }
    }
}
