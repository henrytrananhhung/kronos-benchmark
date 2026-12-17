// Language-neutral contracts. The jar holds resources only, so there is no Java code to depend on.
plugins {
    `java-library`
}

dependencies {
    testImplementation(libs.json.schema.validator)
}

tasks.processResources {
    from("openapi") { into("kronos/openapi") }
    from("schemas") { into("kronos/schemas") }
    from("examples") { into("kronos/examples") }
    from("README.md") { into("kronos") }
}
