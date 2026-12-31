// REST API of the portal. The Angular files are added in the container image, see portal/Dockerfile.
plugins {
    java
    alias(libs.plugins.spring.boot)
}

dependencies {
    modules {
        module("org.springframework.boot:spring-boot-starter-logging") {
            replacedBy("org.springframework.boot:spring-boot-starter-log4j2", "Log4j 2 instead of Logback (decision 110)")
        }
    }
    implementation(project(":core"))
    implementation(project(":contract"))
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.log4j2)
    implementation(libs.mapstruct)
    compileOnly(libs.lombok)
    // In this order: MapStruct needs what Lombok has generated.
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.lombok.mapstruct.binding)
    annotationProcessor(libs.mapstruct.processor)

    testImplementation(libs.spring.boot.starter.test)
}

tasks.jar {
    enabled = false
}

// For the download of the documentation: the guides for participants, and the texts that the frontend shows under
// Troubleshooting. The contract comes with its own module.
tasks.processResources {
    val troubleshooting = file("../frontend/src/app/features/application/utils/troubleshooting.json")
    from(rootProject.tasks.named("participantGuides")) { into("kronos/docs") }
    from(troubleshooting) { into("documentation") }
    // Without the file, the build stops. A copy alone would leave it out silently.
    inputs.file(troubleshooting).withPathSensitivity(PathSensitivity.RELATIVE)
}

tasks.test {
    // OperationCatalogueTest reads it, so a change there has to run the tests again.
    inputs.file("../frontend/src/app/shared/models/operations.ts").withPathSensitivity(PathSensitivity.RELATIVE)
}
