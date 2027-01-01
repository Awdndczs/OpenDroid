plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The manifest upstream keeps its package attribute (aapt2 link needs it); the Android Gradle
// Plugin wants it gone and takes the package from `namespace`. Build from a stripped copy so the
// file stays as upstream ships it.
val strippedManifest = layout.buildDirectory.file("gradle/AndroidManifest.xml")
val stripManifest = tasks.register("stripManifest") {
    val source = file("AndroidManifest.xml")
    inputs.file(source)
    outputs.file(strippedManifest)
    doLast {
        val out = strippedManifest.get().asFile
        out.parentFile.mkdirs()
        out.writeText(source.readText().replace(Regex("\\s+package=\"[^\"]*\""), ""))
    }
}

// app/hidden-api are stubs of framework classes javac needs but the app never ships:
// compile them into a jar that is on the classpath only.
val hiddenApiJar = layout.buildDirectory.file("hidden-api/hidden-api.jar")
val hiddenApiClasses = layout.buildDirectory.dir("hidden-api/classes")
val buildHiddenApi = tasks.register("buildHiddenApi") {
    val sources = fileTree("hidden-api") { include("**/*.java") }
    val androidJar = providers.provider {
        val sdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        listOf("$sdk/platforms/android-37.0/android.jar", "$sdk/platforms/android-37/android.jar",
            "$sdk/platforms/android-36/android.jar")
            .map(::file).firstOrNull { it.isFile }
            ?: throw GradleException("Install Android SDK Platform 37 (ANDROID_HOME=$sdk)")
    }
    inputs.files(sources)
    inputs.file(androidJar)
    outputs.file(hiddenApiJar)
    doLast {
        fun run(vararg cmd: String) {
            val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0) throw GradleException("${cmd.first()} failed:\n$out")
        }
        val classes = hiddenApiClasses.get().asFile
        classes.deleteRecursively()
        classes.mkdirs()
        val java = "${System.getProperty("java.home")}/bin"
        run("$java/javac", "--release", "8", "-nowarn", "-Xlint:-options",
            "-cp", androidJar.get().path, "-d", classes.path,
            *sources.files.map { it.path }.toTypedArray())
        val jar = hiddenApiJar.get().asFile
        jar.parentFile.mkdirs()
        run("$java/jar", "cf", jar.path, "-C", classes.path, ".")
    }
}

android {
    namespace = "dev.idroid.panel"
    compileSdkVersion("android-37.0")
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.idroid.open"
        minSdk = 26
        targetSdk = 37
        versionCode = 1325
        versionName = "0.15.780"
    }

    sourceSets["main"].apply {
        manifest.srcFile(strippedManifest.get().asFile.path)
        java.srcDirs("src")
        kotlin.srcDirs("src")
        res.srcDirs("res")
        // assets-prebuilt holds what the reference package's assets/ has, put there by
        // scripts/build-gradle.sh before the build.
        // assets-prebuilt holds the reference package's assets/ directory itself, so its
        // children are the APK's assets' children: point at it, not at its parent.
        assets.srcDirs("assets", "assets-prebuilt/assets")
        jniLibs.srcDirs("jniLibs")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    signingConfigs {
        create("panel") {
            storeFile = file("signing/debug.keystore")
            storePassword = "android"
            keyAlias = "debug"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // run-as puts the firmware into the app's data directory: the package stays debuggable.
            isDebuggable = true
            signingConfig = signingConfigs.getByName("panel")
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module")
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

tasks.withType<JavaCompile>().configureEach { dependsOn(buildHiddenApi) }
tasks.matching { it.name.startsWith("process") && it.name.endsWith("Manifest") }
    .configureEach { dependsOn(stripManifest) }

dependencies {
    compileOnly(files(hiddenApiJar))
    // annotation comes from Compose at a newer revision; the old jar would duplicate its classes.
    implementation(fileTree("libs/runtime") { include("*.jar"); exclude("androidx-annotation-*.jar") })

    val compose = "1.12.0"
    implementation("androidx.compose.ui:ui:$compose")
    implementation("androidx.compose.foundation:foundation:$compose")
    implementation("androidx.compose.runtime:runtime:$compose")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    implementation("com.github.HaoZai000.SoftGlass:softglass:0.1.7")
    implementation("io.github.kyant0:backdrop:2.0.2")
}