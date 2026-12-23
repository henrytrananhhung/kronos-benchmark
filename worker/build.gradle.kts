plugins {
    application
}

application {
    mainClass = "com.kronos.benchmark.worker.cli.WorkerApplication"
}

dependencies {
    implementation(project(":core"))
    implementation(libs.picocli)
    implementation(libs.slf4j.api)
    runtimeOnly(libs.log4j.core)
    runtimeOnly(libs.log4j.slf4j2.impl)
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)

    testImplementation(libs.awaitility)
}
