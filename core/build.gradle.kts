// Plain Java library shared by the worker and, later, the portal backend. No Spring, Docker or cloud SDK here.
plugins {
    `java-library`
}

dependencies {
    api(platform(libs.spring.boot.bom))
    api(libs.jackson.databind)
    implementation(project(":contract"))
    implementation(libs.json.schema.validator)
}

// IntegrationKitTest reads the packed kit and compares it with its sources.
val integrationKit = rootProject.layout.buildDirectory.file("distributions/kronos-integration-kit.zip")
tasks.test {
    dependsOn(":integrationKit")
    inputs.file(integrationKit).withPropertyName("integrationKit").withPathSensitivity(PathSensitivity.NONE)
    inputs.dir(rootProject.layout.projectDirectory.dir("integration-kit")).withPropertyName("kitTexts")
    systemProperty("kronos.integration-kit", integrationKit.get().asFile.absolutePath)
    systemProperty("kronos.root", rootProject.layout.projectDirectory.asFile.absolutePath)
}
