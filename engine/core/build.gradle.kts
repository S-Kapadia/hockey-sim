plugins {
    `java-library`
}

dependencies {
    api(libs.sqlite.jdbc)
    api(libs.tomlj)
    api(libs.jackson.databind)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}

tasks.test {
    useJUnitPlatform { excludeTags("calibration") }
    systemProperty("paramsDir", rootProject.projectDir.parentFile.resolve("params").absolutePath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
}

tasks.register<Test>("calibrationReport") {
    description = "Runs the long 1,000-game E2 calibration reports."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("calibration") }
    systemProperty("paramsDir", rootProject.projectDir.parentFile.resolve("params").absolutePath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
    shouldRunAfter(tasks.test)
}
