// Reference participant. It must not depend on :core, because real participants cannot.
plugins {
    java
    alias(libs.plugins.spring.boot)
}

dependencies {
    implementation(libs.spring.boot.starter.webmvc)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.mapstruct)
    compileOnly(libs.lombok)
    // In this order: MapStruct needs what Lombok has generated.
    annotationProcessor(libs.lombok)
    annotationProcessor(libs.lombok.mapstruct.binding)
    annotationProcessor(libs.mapstruct.processor)

    testImplementation(project(":contract"))
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.json.schema.validator)
}

tasks.jar {
    enabled = false
}
