buildscript {
    dependencies {
        constraints {
            // Spring Boot's Gradle plugin brings 3.16.0 (CVE-2025-48924). Only for the build; remove it when the plugin brings 3.18.0.
            classpath(libs.commons.lang3)
        }
    }
}

plugins {
    base
    alias(libs.plugins.spring.boot) apply false
}

// The Claude Code plugin for participants (decision 89): its own texts in integration-kit/, plus the contract and the two
// participant guides, copied unchanged into skills/integrate/. Links that lead out of the plugin become plain text.
// build/kronos-marketplace/ is exactly what the distribution repository holds. KronosPluginTest in core checks it.
val pluginDocs = listOf("integration-guide.md", "workloads.md")
val pluginSources = listOf("integration-kit", "contract/README.md", "contract/openapi", "contract/schemas", "contract/examples")
    .plus(pluginDocs.map { "docs/$it" })
val pluginSchemas = listOf("participant-configuration.schema.json", "management-api.schema.json")
val pluginCommit = providers.exec {
    commandLine(listOf("git", "log", "-1", "--format=%h %cs", "--") + pluginSources + "build.gradle.kts")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }
val pluginChanged = providers.exec {
    commandLine(listOf("git", "status", "--porcelain", "--") + pluginSources + "build.gradle.kts")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.isNotBlank() }

// release.json: which plugin, for which version of the Kronos configuration, built from which sources.
val kronosPluginRelease = tasks.register("kronosPluginRelease") {
    val manifest = layout.projectDirectory.file("integration-kit/.claude-plugin/plugin.json")
    val schemas = pluginSchemas.map { layout.projectDirectory.file("contract/schemas/$it") }
    val file = layout.buildDirectory.file("kronos-plugin-release/release.json")
    val commit = pluginCommit
    val changed = pluginChanged
    inputs.file(manifest)
    inputs.files(schemas)
    inputs.property("commit", commit)
    inputs.property("changed", changed)
    outputs.file(file)
    doLast {
        @Suppress("UNCHECKED_CAST")
        fun read(path: java.io.File) = groovy.json.JsonSlurper().parse(path) as Map<String, Any?>
        val plugin = read(manifest.asFile)
        val participant = read(schemas.first().asFile)
        @Suppress("UNCHECKED_CAST")
        val specVersion = ((participant["properties"] as Map<String, Any?>)["specVersion"] as Map<String, Any?>)["const"]
        @Suppress("UNCHECKED_CAST")
        val engines = plugin["engines"] as Map<String, Any?>
        val digest = { bytes: ByteArray ->
            java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        }
        val release = linkedMapOf(
            "pluginVersion" to plugin["version"],
            "configurationSpecVersions" to listOf(specVersion),
            "kronosSources" to commit.get() + (if (changed.get()) ", with uncommitted changes" else ""),
            "schemas" to schemas.associate { it.asFile.name to digest(it.asFile.readBytes()) },
            // Node 24 is the oldest LTS line still supported until 2028 (decision 89).
            "requires" to linkedMapOf("claudeCode" to engines["claude-code"], "node" to ">=24"))
        file.get().asFile.writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(release)) + "\n")
    }
}

// The two guides as participants get them, in the plugin and in the download of the portal: unchanged, except that a link
// to a document that they do not get becomes plain text.
val participantGuides = tasks.register<Sync>("participantGuides") {
    into(layout.buildDirectory.dir("participant-guides"))
    val published = Regex("^(contract/(README\\.md|openapi/.*|examples/.*|schemas/(participant-configuration|management-api)\\.schema\\.json)|docs/(" +
        pluginDocs.joinToString("|") { Regex.escape(it) } + ")|contract(/(openapi|schemas|examples(/[a-z-]+)?))?)$")
    val link = Regex("\\[([^\\]]+)]\\(([^)\\s]+)\\)")
    from("docs") { include(pluginDocs) }
    filter { line ->
        link.replace(line) { match ->
            val target = match.groupValues[2]
            val file = target.substringBefore('#')
            val local = file.isNotEmpty() && !target.contains("://") && !target.startsWith("mailto:")
            val path = if (local) java.io.File("docs/$file").normalize().invariantSeparatorsPath else ""
            if (!local || published.matches(path)) match.value
            else match.groupValues[1]
        }
    }
}

tasks.register<Sync>("kronosPlugin") {
    group = "distribution"
    description = "Builds the Kronos plugin for Claude Code and its marketplace, as the distribution repository holds them."
    into(layout.buildDirectory.dir("kronos-marketplace"))
    from("integration-kit/distribution") {
        include("README.md")
    }
    from("integration-kit/distribution") {
        include("gitattributes")
        rename { ".gitattributes" }
    }
    into(".claude-plugin") {
        from("integration-kit/distribution") { include("marketplace.json") }
    }
    into("plugins/kronos") {
        from("integration-kit") { include(".claude-plugin/plugin.json", "README.md", "skills/**", "hooks/**") }
        from(kronosPluginRelease)
        into("skills/integrate/contract") {
            from("contract") {
                include("README.md", "openapi/**", "examples/**")
                include(pluginSchemas.map { "schemas/$it" })
            }
        }
        into("skills/integrate/docs") {
            from(participantGuides)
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
            "annotationProcessor"(bom)
            "testImplementation"(rootProject.libs.junit.jupiter)
            "testImplementation"(rootProject.libs.assertj.core)
            "testRuntimeOnly"(rootProject.libs.junit.platform.launcher)
        }

        tasks.withType<JavaCompile>().configureEach {
            options.encoding = "UTF-8"
            // "processing" warns about annotations without a processor; "serial" about exceptions without a version ID.
            options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-serial", "-Werror", "-parameters"))
            // Gradle does not know that Lombok reads this file.
            inputs.file(rootProject.layout.projectDirectory.file("lombok.config")).withPropertyName("lombokConfig")
                .withPathSensitivity(PathSensitivity.RELATIVE)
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
