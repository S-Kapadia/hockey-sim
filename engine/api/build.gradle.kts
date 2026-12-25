plugins {
    id("org.springframework.boot") version "4.0.10"
    id("io.spring.dependency-management") version "1.1.7"
    java
}

val webDirectory = rootProject.projectDir.parentFile.resolve("web")
val webDist = webDirectory.resolve("dist")
val npmCommand = if (System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm"

val npmCi = tasks.register<Exec>("npmCi") {
    group = "frontend"
    description = "Install the locked frontend dependencies."
    workingDir = webDirectory
    commandLine(npmCommand, "ci")
    inputs.file(webDirectory.resolve("package.json"))
    inputs.file(webDirectory.resolve("package-lock.json"))
    outputs.dir(webDirectory.resolve("node_modules"))
}

val buildFrontend = tasks.register<Exec>("buildFrontend") {
    group = "frontend"
    description = "Build the Vite app for the Spring Boot static resource directory."
    dependsOn(npmCi)
    workingDir = webDirectory
    commandLine(npmCommand, "run", "build")
    inputs.files(fileTree(webDirectory.resolve("src")), webDirectory.resolve("index.html"),
        fileTree(webDirectory.resolve("public")), webDirectory.resolve("package.json"),
        webDirectory.resolve("vite.config.ts"), webDirectory.resolve("tsconfig.json"),
        webDirectory.resolve("tsconfig.app.json"), webDirectory.resolve("tsconfig.node.json"))
    outputs.dir(webDist)
}

val prepareFrontendForBootRun = tasks.register<Copy>("prepareFrontendForBootRun") {
    group = "frontend"
    dependsOn(buildFrontend)
    from(webDist)
    into(layout.buildDirectory.dir("frontend-runtime/static"))
}

val appTaskRequested = gradle.startParameter.taskNames.any {
    it.substringAfterLast(':') in setOf("bootJar", "bootRun", "runLocal")
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    if (appTaskRequested) dependsOn(buildFrontend)
    from(webDist) { into("BOOT-INF/classes/static") }
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    if (appTaskRequested) {
        dependsOn(prepareFrontendForBootRun)
        classpath += files(layout.buildDirectory.dir("frontend-runtime"))
    }
}

tasks.register("runLocal") {
    group = "application"
    description = "Build the frontend and run the local single-process API and web app."
    dependsOn(tasks.named("bootRun"))
}

dependencies {
    implementation(project(":core"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
}

tasks.withType<JavaCompile> {
    options.release.set(21)
}

tasks.test {
    useJUnitPlatform()
    systemProperty("paramsDir", rootProject.projectDir.parentFile.resolve("params").absolutePath)
    systemProperty("repoRoot", rootProject.projectDir.parentFile.absolutePath)
}
