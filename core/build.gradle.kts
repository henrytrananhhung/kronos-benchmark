// Plain Java library shared by the worker and, later, the portal backend. No Spring, Docker or cloud SDK here.
plugins {
    `java-library`
}

dependencies {
    api(platform(libs.spring.boot.bom))
    api(libs.jackson.databind)
    // Checks the sign-in of Identity-Aware Proxy, for the portal and the launcher.
    api(libs.nimbus.jose.jwt)
    implementation(project(":contract"))
    implementation(libs.json.schema.validator)
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
}

// KronosPluginTest reads the built plugin and its marketplace and compares them with their sources.
val kronosPlugin = rootProject.layout.buildDirectory.dir("kronos-marketplace")
tasks.test {
    dependsOn(":kronosPlugin")
    inputs.dir(kronosPlugin).withPropertyName("kronosPlugin").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(rootProject.layout.projectDirectory.dir("integration-kit")).withPropertyName("pluginTexts")
    systemProperty("kronos.plugin", kronosPlugin.get().asFile.absolutePath)
    systemProperty("kronos.root", rootProject.layout.projectDirectory.asFile.absolutePath)
}
