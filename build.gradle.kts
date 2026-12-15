plugins {
	java
	id("com.gradleup.shadow") version "9.6.1"
	id("one.epicsoft.depcheck") version "0.6.1"
}

group = "net.luis"
version = "2.4.1"

java {
	toolchain {
		languageVersion.set(JavaLanguageVersion.of(25))
	}
}

repositories {
	// shared-core (sudoku-lib) and LUtils
	maven {
		url = uri("https://artifact.luis-st.net/maven/libraries/")
	}
	mavenCentral()
}

dependencies {
	// shared-core (grid, generator, solver, key derivation) - exact version, never a range
	implementation(libs.sudoku.lib)

	// LUtils - its net.luis.utils.io.database package is this server's SQL layer.
	// The published POM carries no dependency metadata, so LUtils' own runtime requirements are
	// declared here by hand; dropping any of them fails at runtime rather than at compile time.
	implementation(libs.lutils)
	implementation(libs.guava)
	implementation(libs.apache.commons.lang3)
	implementation(libs.jetbrains.annotations)

	// Javalin
	implementation(libs.javalin)
	implementation(libs.javalin.bundle)
	
	// OpenAPI
	implementation(libs.javalin.openapi.plugin)
	implementation(libs.javalin.swagger.plugin)
	annotationProcessor(libs.javalin.openapi.annotation.processor)
	
	// Jackson JSON
	implementation(libs.jackson.databind)
	
	// JWT (nimbus-jose-jwt)
	implementation(libs.nimbus.jose.jwt)
	
	// Logging
	implementation(libs.log4j2.api)
	implementation(libs.log4j2.core)
	implementation(libs.log4j2.slf4j2.impl)
	
	// Database
	implementation(libs.hikaricp)
	implementation(libs.postgresql)
	
	// Nullability
	implementation(libs.jspecify)
	
	// Testing
	testImplementation(platform("org.junit:junit-bom:6.1.3"))
	testImplementation("org.junit.jupiter:junit-jupiter")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	// Integration tests run against a real Postgres: the invariants that matter here are transactional
	// (advisory locks, conditional updates, FOR UPDATE) and an in-memory database cannot prove them.
	testImplementation(libs.testcontainers.postgresql)
	testImplementation(libs.testcontainers.junit)
}

// The running server has to be able to name its own build (`GET /health`), and the version is declared
// here - so it is written into a resource the jar carries rather than copied into a Java constant that
// would then have to be bumped twice. On the main resources, so tests and `./gradlew run` see the same
// value the shipped jar does.
val versionResourceDir = layout.buildDirectory.dir("generated/version")
val generateVersionResource = tasks.register("generateVersionResource") {
	description = "Writes the project version into a resource the server reads at runtime"
	group = "api"

	inputs.property("version", version.toString())
	outputs.dir(versionResourceDir)

	doLast {
		val file = versionResourceDir.get().file("net/luis/sudoku/version.properties").asFile
		file.parentFile.mkdirs()
		file.writeText("version=$version\n")
	}
}

sourceSets["main"].resources.srcDir(generateVersionResource.map { versionResourceDir.get() })

tasks.test {
	useJUnitPlatform()
}

// Fails the build on any newer stable version of a library, a plugin or the Gradle wrapper
depsUpdate {
	failOnUpdates = true
	// sudoku-lib and LUtils are not on Maven Central, so deps.dev does not know them
	mavenRepositories = listOf("https://artifact.luis-st.net/maven/libraries/")
}

tasks.register<JavaExec>("run") {
	description = "Runs the application"
	group = "api"
	
	mainClass.set("net.luis.sudoku.Application")
	classpath = sourceSets["main"].runtimeClasspath
	
	enableAssertions = true
	standardInput = System.`in`
	args = listOf()
}

val generateOpenApi = tasks.register("generateOpenApi") {
	description = "Generates the OpenAPI specification file"
	group = "api"
	
	dependsOn(tasks.compileJava)
	
	val source = layout.buildDirectory.file("classes/java/main/openapi-plugin/openapi-default.json")
	val target = layout.projectDirectory.file("openapi.json")
	
	inputs.file(source)
	outputs.file(target)
	
	doLast {
		source.get().asFile.copyTo(target.asFile, overwrite = true)
	}
}

tasks.compileJava {
	finalizedBy(generateOpenApi)
}

tasks.shadowJar {
	group = "api"

	// The Dockerfile copies build/libs/Sudoku-Server.jar, so the fat jar carries no version in its
	// file name and the image build never has to be touched when the version is bumped.
	archiveClassifier.set("")
	archiveVersion.set("")
	mergeServiceFiles()
	manifest {
		attributes("Main-Class" to "net.luis.sudoku.Application")
	}
}

