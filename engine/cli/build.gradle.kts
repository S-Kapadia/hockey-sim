plugins {
    application
}

dependencies {
    implementation(project(":core"))

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}

tasks.test {
    useJUnitPlatform { excludeTags("slow") }
    systemProperty("testClasspath", sourceSets.main.get().runtimeClasspath.asPath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
}

tasks.register<Test>("slowTest") {
    description = "Runs full-season and cross-process season integration tests."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("slow") }
    systemProperty("testClasspath", sourceSets.main.get().runtimeClasspath.asPath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
    shouldRunAfter(tasks.test)
}

application {
    mainClass.set("com.hockeysim.cli.Main")
}
