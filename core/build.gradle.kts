plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}
kotlin { jvmToolchain(17) }
sourceSets.main { resources.srcDir("../fixtures") }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.xerial:sqlite-jdbc:3.49.1.0")
}
tasks.register<JavaExec>("simulate") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("power.SimulateKt")
    workingDir = rootProject.projectDir
}

tasks.register("simClasspath") {
    dependsOn(tasks.testClasses)
    val output = rootProject.layout.buildDirectory.file("sim-classpath.txt")
    doLast {
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(sourceSets.test.get().runtimeClasspath.asPath)
        }
    }
}
