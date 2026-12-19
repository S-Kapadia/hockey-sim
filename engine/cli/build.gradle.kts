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
    useJUnitPlatform()
    systemProperty("testClasspath", sourceSets.main.get().runtimeClasspath.asPath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
}

application {
    mainClass.set("com.hockeysim.cli.Main")
}
