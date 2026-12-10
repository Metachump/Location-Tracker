plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { jvmToolchain(17) }
tasks.register<JavaExec>("engineChecks") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("family.tracker.core.EngineChecksKt")
}
tasks.named("check") { dependsOn("engineChecks") }
