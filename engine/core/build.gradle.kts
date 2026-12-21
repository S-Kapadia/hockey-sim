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
    useJUnitPlatform()
    systemProperty("paramsDir", rootProject.projectDir.parentFile.resolve("params").absolutePath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
}
