plugins {
    base
    alias(libs.plugins.spring.boot) apply false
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
