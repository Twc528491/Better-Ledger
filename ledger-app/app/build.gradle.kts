import com.android.tools.profgen.ArtProfile
import com.android.tools.profgen.ArtProfileSerializer
import com.android.tools.profgen.MetadataVersion

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/**
 * 把编译好的 Baseline Profile 另存一份到 assets/art-profile/baseline.prof（Android 12 起的 015 格式）。
 *
 * 默认的 assets/dexopt/baseline.prof 只有应用商店会在安装时使用；直接安装 APK 的，要等系统空闲时（往往是夜里充电时）
 * 才编译，刚装好的一段时间界面会卡。较新的系统安装时会读这一份，装好就已经编译。旧系统不认识它，没有影响。
 */
abstract class EmbedArtProfile : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val profile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val metadata: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun embed() {
        val rules = checkNotNull(ArtProfile(profile.get().asFile)) { "无法读取 baseline.prof" }
        val classes = checkNotNull(ArtProfile(metadata.get().asFile)) { "无法读取 baseline.profm" }
        val target = output.get().file("art-profile/baseline.prof").asFile
        target.parentFile.mkdirs()
        target.outputStream().use { rules.addMetadata(classes, MetadataVersion.V_002).save(it, ArtProfileSerializer.V0_1_5_S) }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val compile = "compileReleaseArtProfile"
        val embed = tasks.register<EmbedArtProfile>("embedReleaseArtProfile") {
            dependsOn(compile)
            profile.set(layout.buildDirectory.file("intermediates/binary_art_profile/release/$compile/baseline.prof"))
            metadata.set(layout.buildDirectory.file("intermediates/binary_art_profile_metadata/release/$compile/baseline.profm"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(embed, EmbedArtProfile::output)
    }
}

/*
 * 正式签名：从用户级 ~/.gradle/gradle.properties（或 ORG_GRADLE_PROJECT_BETTER_LEDGER_* / BETTER_LEDGER_* 环境变量）读取，
 * 密钥文件与密码都不进仓库。四项都配置时 release 包用正式密钥签名；
 * - 本机环境：四项均未配置时退回本机 debug 签名（仅可全新安装，不能覆盖升级正式版）。
 * - CI 环境（CI=true）：执行 Release 构建时若签名配置不完整或 keystore 文件不存在，直接失败，严禁回退 debug 签名。
 */
val isCi = System.getenv("CI") == "true"
val isReleaseBuildRequested = gradle.startParameter.taskNames.any { task ->
    task.contains("Release", ignoreCase = true) ||
        task.equals("build", ignoreCase = true) ||
        task.endsWith(":build", ignoreCase = true) ||
        task.equals("assemble", ignoreCase = true) ||
        task.endsWith(":assemble", ignoreCase = true)
}
val releaseSigningKeys = listOf(
    "BETTER_LEDGER_STORE_FILE",
    "BETTER_LEDGER_STORE_PASSWORD",
    "BETTER_LEDGER_KEY_ALIAS",
    "BETTER_LEDGER_KEY_PASSWORD",
)
val releaseSigningValues = releaseSigningKeys.associateWith { key ->
    providers.gradleProperty(key).orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(key).orNull?.takeIf { it.isNotBlank() }
}
val releaseSigning: Map<String, String>? = when (releaseSigningValues.values.count { it != null }) {
    0 -> null
    releaseSigningKeys.size -> releaseSigningValues.mapValues { it.value!! }
    else -> throw GradleException(
        "正式签名配置不完整，缺少：" +
            releaseSigningValues.filterValues { it == null }.keys.joinToString() +
            "（见 README「正式签名」）",
    )
}
val releaseStoreFile = releaseSigning?.getValue("BETTER_LEDGER_STORE_FILE")?.let { file(it) }
if (isReleaseBuildRequested) {
    if (isCi) {
        if (releaseSigning == null) {
            throw GradleException(
                "CI 环境下执行 Release 构建必须配置完整的 BETTER_LEDGER_*（或 ORG_GRADLE_PROJECT_BETTER_LEDGER_*）签名参数，严禁回退 debug 签名。",
            )
        }
        if (releaseStoreFile == null || !releaseStoreFile.isFile) {
            throw GradleException(
                "CI 环境下正式签名 keystore 文件不存在：${releaseStoreFile?.absolutePath ?: "<empty>"}",
            )
        }
    } else if (releaseSigning == null) {
        logger.warn(
            "未配置正式签名（BETTER_LEDGER_*），release 包改用本机 debug 签名：" +
                "只能全新安装，不能覆盖升级正式版。见 README「正式签名」。",
        )
    } else if (releaseStoreFile == null || !releaseStoreFile.isFile) {
        throw GradleException(
            "正式签名 keystore 文件不存在：${releaseStoreFile?.absolutePath ?: "<empty>"}",
        )
    }
}

android {
    namespace = "io.github.twc528491.betterledger"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.twc528491.betterledger"
        minSdk = 26
        targetSdk = 36
        versionCode = 28
        versionName = "1.0.0-beta.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseSigning != null) {
            create("release") {
                storeFile = file(releaseSigning.getValue("BETTER_LEDGER_STORE_FILE"))
                storePassword = releaseSigning.getValue("BETTER_LEDGER_STORE_PASSWORD")
                keyAlias = releaseSigning.getValue("BETTER_LEDGER_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("BETTER_LEDGER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // 与正式版并存：跑仪器测试不会覆盖或卸载日常使用的 App。
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 有正式签名配置就用正式密钥；CI 下绝不回退 debug 签名。
            signingConfig = when {
                releaseSigning != null -> signingConfigs.getByName("release")
                isCi -> null
                else -> signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // 生成 locales_config，Android 13+ 系统“应用语言”设置中可直接切换。
        generateLocaleConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    sourceSets {
        // MigrationTestHelper 读取导出的 Room Schema
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    // Room schema export for migration tests.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
