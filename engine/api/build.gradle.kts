plugins {
    id("org.springframework.boot") version "4.0.10"
    id("io.spring.dependency-management") version "1.1.7"
    java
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
