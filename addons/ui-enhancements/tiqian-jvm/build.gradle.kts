import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { kotlin("multiplatform") }

val tiqianRoot = layout.projectDirectory.dir("../vendor/tiqian")
val generatedRoot = tiqianRoot.dir("engine-haxe/out/kotlin-f32")
val compilerRoot = tiqianRoot.dir(".haxelib/boring/git")
val sourceRevision = providers.exec {
    commandLine("git", "-C", tiqianRoot.asFile.absolutePath, "rev-parse", "HEAD")
}.standardOutput.asText.map { it.trim() }
val flakeLock = groovy.json.JsonSlurper().parse(tiqianRoot.file("flake.lock").asFile) as Map<*, *>
val compilerNode = (flakeLock["nodes"] as Map<*, *>)["boring"] as Map<*, *>
val compilerRevision = (compilerNode["locked"] as Map<*, *>)["rev"] as String

group = "org.tiqian.nfr"
version = "0.1.0-${sourceRevision.get().take(12)}"
base { archivesName.set("nfr-tiqian-jvm") }
repositories { mavenCentral() }

val generateTiqianKotlin = tasks.register<Exec>("generateTiqianKotlin") {
    group = "build"
    description = "Generates Tiqian's pinned Haxe engine through the upstream boring driver."
    workingDir(tiqianRoot)
    inputs.files(fileTree(tiqianRoot.dir("engine-haxe")) {
        include("src/**", "macros/**", "tests/**", "data/**")
    })
    inputs.files(tiqianRoot.file("boring.json"), tiqianRoot.file("flake.lock"))
    inputs.files(rootProject.fileTree("tools/tiqian"))
    inputs.property("sourceRevision", sourceRevision)
    inputs.property("compilerRevision", compilerRevision)
    inputs.property("driverOverride", providers.gradleProperty("tiqian_boring_executable").orElse(""))
    inputs.property("hostOs", System.getProperty("os.name"))
    outputs.dir(generatedRoot.dir("gen"))
    outputs.dir(generatedRoot.dir("gen-tests"))
    val provenance = layout.buildDirectory.file("tiqian-generation.properties")
    outputs.file(provenance)

    val executable = providers.gradleProperty("tiqian_boring_executable")
    if (executable.isPresent) {
        commandLine(executable.get(), "gen", "kotlin-f32", "--project", "boring.json")
    } else if (System.getProperty("os.name").startsWith("Windows")) {
        commandLine("python", rootProject.file("tools/tiqian/generate-windows.py").absolutePath,
            tiqianRoot.asFile.absolutePath)
    } else {
        commandLine("nix", "develop", "--impure", "--file",
            rootProject.file("tools/tiqian/kotlin-shell.nix").absolutePath,
            "-c", "boring", "gen", "kotlin-f32", "--project", "boring.json")
    }
    doFirst {
        check(tiqianRoot.file("engine-haxe/src/org/tiqian/layout/ParagraphLayoutEngine.hx").asFile.isFile) {
            "Missing Tiqian submodule. Initialize addons/ui-enhancements/vendor/tiqian at the recorded revision."
        }
        // nix develop stages the compiler view itself; a native driver must have it prepared.
        if (executable.isPresent) {
            val marker = compilerRoot.file(".boring-flake-revision").asFile
            check(marker.isFile && marker.readText().trim() == compilerRevision) {
                "Prepare the boring compiler from Tiqian's flake.lock ($compilerRevision). " +
                    "See addons/ui-enhancements/tiqian-jvm/README.md."
            }
        }
    }
    doLast {
        check(fileTree(generatedRoot.dir("gen")).matching { include("**/ParagraphLayoutEngine.kt") }.files.isNotEmpty()) {
            "The boring driver completed without generating the Tiqian Kotlin engine."
        }
        provenance.get().asFile.apply {
            parentFile.mkdirs()
            val patch = if (!executable.isPresent && System.getProperty("os.name").startsWith("Windows"))
                "normalize-kotlin-relative-path-separators" else "none"
            writeText("tiqianRevision=${sourceRevision.get()}\nboringRevision=$compilerRevision\nbundle=kotlin-f32\ncompilerPatch=$patch\n")
        }
    }
}

kotlin {
    jvmToolchain(25)
    jvm { compilerOptions.jvmTarget.set(JvmTarget.JVM_25) }
    sourceSets {
        commonMain {
            kotlin.setSrcDirs(listOf(generatedRoot.dir("gen")))
            resources.setSrcDirs(listOf(generatedRoot.dir("gen/resources")))
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
    dependsOn(generateTiqianKotlin)
}
tasks.named("jvmProcessResources") { dependsOn(generateTiqianKotlin) }

// The upstream generated tests have their own runner rather than JUnit annotations.
val jvmMainCompilation = kotlin.targets.getByName("jvm").compilations.getByName("main")
val generatedTestCompilation = kotlin.targets.getByName("jvm").compilations.create("generatedTest")
generatedTestCompilation.associateWith(jvmMainCompilation)
generatedTestCompilation.defaultSourceSet.kotlin.setSrcDirs(listOf(generatedRoot.dir("gen-tests")))
generatedTestCompilation.compileTaskProvider.configure { dependsOn(generateTiqianKotlin) }
tasks.register<JavaExec>("generatedTestSuite") {
    group = "verification"
    description = "Runs Tiqian's generated Kotlin test suite."
    dependsOn(generatedTestCompilation.compileTaskProvider)
    mainClass.set("TestMainKt")
    classpath = files(generatedTestCompilation.output.allOutputs, jvmMainCompilation.output.allOutputs) +
        files(generatedRoot.dir("gen/resources")) +
        configurations.named("jvmRuntimeClasspath").get()
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(25)) })
    environment("BORING_TEST_TIMEOUT_MS", "600000")
    environment("BORING_TEST_RESULTS", layout.buildDirectory.file("test-results/generated-suite.jsonl").get().asFile.absolutePath)
    workingDir(tiqianRoot)
    doFirst {
        layout.buildDirectory.file("test-results/generated-suite.jsonl").get().asFile.apply {
            parentFile.mkdirs()
            writeText("")
        }
    }
}

tasks.named<Jar>("jvmJar") {
    dependsOn(generateTiqianKotlin)
    from(tiqianRoot.file("LICENSE")) { into("META-INF"); rename { "LICENSE-Tiqian.txt" } }
    from(compilerRoot.file("LICENSE")) { into("META-INF"); rename { "LICENSE-Boring.txt" } }
    from(layout.buildDirectory.file("tiqian-generation.properties")) { into("META-INF") }
    manifest.attributes("Tiqian-Revision" to sourceRevision.get(), "Boring-Revision" to compilerRevision)
}
