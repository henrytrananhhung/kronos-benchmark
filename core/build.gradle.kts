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
