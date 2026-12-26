import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.mbios.line.hook"
    compileSdk = 37

    defaultConfig {
        minSdk = 30
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        error += "MissingTranslation"
        checkReleaseBuilds = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core-contract"))
    compileOnly(libs.libxposed.api)
    compileOnly(libs.androidx.annotation)
    testImplementation(libs.junit)
}

/**
 * Configuration-cache-compatible isolation audit guaranteeing :hook-engine
 * (which executes inside com.whatsapp's UID) never pulls UI, network, root,
 * dynamic-loading, or unsafe Android 17 reflection dependencies or APIs —
 * including transitive and build-variant dependencies.
 */
abstract class VerifyHookEnginePurityTask : DefaultTask() {
    @get:Input
    abstract val variantName: Property<String>

    @get:Input
    abstract val runtimeRootComponent: Property<ResolvedComponentResult>

    @get:Input
    abstract val compileRootComponent: Property<ResolvedComponentResult>

    @get:InputFiles
    abstract val sourceFiles: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val violations = mutableListOf<String>()
        val allowedProjects = setOf(":core-contract")
        val forbiddenGroups = listOf(
            "androidx.compose",
            "com.github.topjohnwu.libsu",
            "com.squareup.okhttp",
            "com.squareup.retrofit",
            "io.ktor",
            "io.github.libxposed:service",
            "androidx.work",
            "androidx.navigation",
            "androidx.biometric",
        )

        val runtimeVisited = mutableSetOf<String>()
        val runtimeModules = mutableListOf<String>()
        val runtimeProjects = mutableListOf<String>()
        walkGraph(runtimeRootComponent.get(), runtimeVisited, runtimeModules, runtimeProjects)

        val compileVisited = mutableSetOf<String>()
        val compileModules = mutableListOf<String>()
        val compileProjects = mutableListOf<String>()
        walkGraph(compileRootComponent.get(), compileVisited, compileModules, compileProjects)

        for (path in (runtimeProjects + compileProjects).distinct()) {
            if (path !in allowedProjects) {
                violations += "[${variantName.get()}] Disallowed project dependency in :hook-engine: $path"
            }
        }
        for (coord in runtimeModules) {
            if (coord.startsWith("io.github.libxposed:api:")) {
                violations += "[${variantName.get()}] io.github.libxposed:api MUST be compileOnly, never runtime/implementation: $coord"
            }
            if (forbiddenGroups.any { coord.startsWith(it) }) {
                violations += "[${variantName.get()}] Forbidden runtime dependency in :hook-engine: $coord"
            }
        }
        for (coord in compileModules) {
            if (forbiddenGroups.any { coord.startsWith(it) }) {
                violations += "[${variantName.get()}] Forbidden compile dependency in :hook-engine: $coord"
            }
        }

        val bannedTokens = listOf(
            "java.net.",
            "javax.net.",
            "okhttp3.",
            "retrofit2.",
            "io.ktor.",
            "HttpURLConnection",
            "URLConnection",
            "DownloadManager",
            "android.webkit.",
            "WebView",
            "Runtime.getRuntime",
            "ProcessBuilder",
            "DexClassLoader",
            "InMemoryDexClassLoader",
            "PathClassLoader",
            "DelegateLastClassLoader",
            "BaseDexClassLoader",
            "System.load(",
            "System.loadLibrary(",
            "javax.script",
            "androidx.compose",
            "com.topjohnwu.superuser",
            "io.github.libxposed.service",
            "android.os.MessageQueue",
            "sun.misc.Unsafe",
            "jdk.internal.misc.Unsafe",
            "SetStaticLongField",
            "SetStaticObjectField",
            "SetStaticIntField",
            "SetStaticBooleanField",
        )
        val bannedRegexes = listOf(
            Regex("""\bURL\s*\("""),
            Regex("""\bSocket\s*\("""),
            Regex("""getDeclaredField\s*\(\s*"(?:modifiers|accessFlags)"\s*\)"""),
        )

        for (file in sourceFiles.files) {
            if (!file.isFile) continue
            val strippedLines = stripCommentsPreservingStringsAndLines(file.readText(Charsets.UTF_8)).lines()
            strippedLines.forEachIndexed { idx, line ->
                for (token in bannedTokens) {
                    if (line.contains(token)) {
                        violations += "${file.name}:${idx + 1} contains forbidden token '$token'"
                    }
                }
                for (regex in bannedRegexes) {
                    if (regex.containsMatchIn(line)) {
                        violations += "${file.name}:${idx + 1} matches forbidden pattern '${regex.pattern}'"
                    }
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Hook-engine purity check failed:\n" + violations.joinToString("\n") { " - $it" },
            )
        }
    }

    private fun walkGraph(
        node: ResolvedComponentResult,
        visited: MutableSet<String>,
        modules: MutableList<String>,
        projects: MutableList<String>,
    ) {
        val id = node.id
        val key = id.displayName
        if (!visited.add(key)) return
        when (id) {
            is ModuleComponentIdentifier -> modules += "${id.group}:${id.module}:${id.version}"
            is ProjectComponentIdentifier -> if (id.projectPath != ":hook-engine") {
                projects += id.projectPath
            }
        }
        for (dep in node.dependencies) {
            if (dep is ResolvedDependencyResult) {
                walkGraph(dep.selected, visited, modules, projects)
            }
        }
    }

    private fun stripCommentsPreservingStringsAndLines(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        var state = 0 // 0=normal, 1=line comment, 2=block comment, 3=string, 4=raw string, 5=char
        var blockDepth = 0
        val interpStack = ArrayDeque<IntArray>() // [enclosingStringState, braceDepth]

        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            val next2 = if (i + 2 < source.length) source[i + 2] else '\u0000'
            val next3 = if (i + 3 < source.length) source[i + 3] else '\u0000'
            when (state) {
                0 -> when {
                    c == '/' && next == '/' -> {
                        state = 1
                        i += 2
                    }
                    c == '/' && next == '*' -> {
                        state = 2
                        blockDepth = 1
                        i += 2
                    }
                    c == '"' && next == '"' && next2 == '"' -> {
                        state = 4
                        out.append("\"\"\"")
                        i += 3
                    }
                    c == '"' -> {
                        state = 3
                        out.append(c)
                        i++
                    }
                    c == '\'' -> {
                        state = 5
                        out.append(c)
                        i++
                    }
                    c == '{' && interpStack.isNotEmpty() -> {
                        interpStack.last()[1]++
                        out.append(c)
                        i++
                    }
                    c == '}' && interpStack.isNotEmpty() -> {
                        val top = interpStack.last()
                        if (top[1] == 0) {
                            interpStack.removeLast()
                            state = top[0]
                        } else {
                            top[1]--
                        }
                        out.append(c)
                        i++
                    }
                    else -> {
                        out.append(c)
                        i++
                    }
                }
                1 -> {
                    if (c == '\n') {
                        state = 0
                        out.append('\n')
                    }
                    i++
                }
                2 -> when {
                    c == '/' && next == '*' -> {
                        blockDepth++
                        i += 2
                    }
                    c == '*' && next == '/' -> {
                        blockDepth--
                        if (blockDepth == 0) state = 0
                        i += 2
                    }
                    c == '\n' -> {
                        out.append('\n')
                        i++
                    }
                    else -> i++
                }
                3 -> {
                    if (c == '\\' && i + 1 < source.length) {
                        out.append(c).append(next)
                        i += 2
                    } else if (c == '$' && next == '{') {
                        interpStack.addLast(intArrayOf(3, 0))
                        out.append("\${")
                        state = 0
                        i += 2
                    } else {
                        out.append(c)
                        if (c == '"') state = 0
                        i++
                    }
                }
                4 -> {
                    if (c == '$' && next == '{') {
                        interpStack.addLast(intArrayOf(4, 0))
                        out.append("\${")
                        state = 0
                        i += 2
                    } else if (c == '"' && next == '"' && next2 == '"' && next3 != '"') {
                        // Only close raw string on the final 3 quotes (handles """x"""" properly).
                        out.append("\"\"\"")
                        state = 0
                        i += 3
                    } else {
                        out.append(c)
                        i++
                    }
                }
                5 -> {
                    out.append(c)
                    if (c == '\\' && i + 1 < source.length) {
                        out.append(next)
                        i += 2
                    } else {
                        if (c == '\'') state = 0
                        i++
                    }
                }
            }
        }
        return out.toString()
    }
}

val verifyHookEnginePurity = tasks.register("verifyHookEnginePurity") {
    group = "verification"
    description = "Enforces strict transitive dependency and API purity across all :hook-engine variants"
}

androidComponents {
    onVariants { variant ->
        val capName = variant.name.replaceFirstChar { it.uppercase() }
        val variantTask = tasks.register<VerifyHookEnginePurityTask>("verify${capName}HookEnginePurity") {
            group = "verification"
            description = "Verifies transitive dependency and API purity for :hook-engine $capName variant"
            variantName.set(variant.name)
            runtimeRootComponent.set(variant.runtimeConfiguration.incoming.resolutionResult.rootComponent)
            compileRootComponent.set(variant.compileConfiguration.incoming.resolutionResult.rootComponent)
            sourceFiles.from(
                fileTree("src/main") {
                    include("**/*.kt", "**/*.java")
                },
            )
        }
        verifyHookEnginePurity.configure {
            dependsOn(variantTask)
        }
    }
}

tasks.matching { it.name == "check" }.configureEach {
    dependsOn(verifyHookEnginePurity)
}
