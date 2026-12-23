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
    runtimeOnly(libs.logback.classic)
    compileOnly(libs.lombok)
    annotationProcessor(libs.lombok)
}
