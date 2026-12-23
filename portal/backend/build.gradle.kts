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
    implementation(libs.nimbus.jose.jwt)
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

tasks.test {
    // OperationCatalogueTest reads it, so a change there has to run the tests again.
    inputs.file("../frontend/src/app/shared/models/operations.ts").withPathSensitivity(PathSensitivity.RELATIVE)
}
