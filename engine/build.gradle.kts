allprojects {
    repositories {
        mavenCentral()
    }
}

tasks.register("slowTest") {
    description = "Runs tagged full-season and cross-process season tests."
    group = "verification"
    dependsOn(":cli:slowTest")
}
