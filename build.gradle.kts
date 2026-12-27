plugins {
    id("java-library")
    id("maven-publish")
    id("signing")
}

group = "io.ltr8"
version = "1.0.1-SNAPSHOT"

repositories {
    mavenCentral()
}

java {
    // Part of the publication, not an extra: a consumer reading this API in an IDE is the audience.
    withSourcesJar()
    withJavadocJar()
}

dependencies {
    implementation("io.ltr8:ltr8-unicode-units:1.0.0")
    testImplementation(platform("org.junit:junit-bom:6.0.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    // Java 21 is the baseline whichever JDK runs the build: javac refuses a language feature or an API newer than it.
    options.release.set(21)
    // -module: javac lints a module name with a component ending in a digit, and `ltr8` is the name.
    // -serial: no ltr8 library is meant to be serialized, so none declares a serialVersionUID.
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-module", "-Xlint:-serial"))
}

tasks.withType<Javadoc> {
    options.encoding = "UTF-8"
    // Every doclint group except `missing`: an obvious accessor is clearer undocumented than wrapped in a restatement
    // of its name. Gradle has no doclint setting, so the flag rides in the key and `-quiet` is a filler value.
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:all,-missing", "-quiet")
}

tasks.withType<Test> {
    useJUnitPlatform()
    // The conformance reader reads these as it runs, so a run is stale once the pin or the suite fetched has moved.
    inputs.file("SUITE_PIN").withPropertyName("suitePin").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree(".suite")).withPropertyName("suite").withPathSensitivity(PathSensitivity.RELATIVE)
}

// What a parse allocates is measured in the interpreter, which allocates exactly what the bytecode does. Compiled code
// can only allocate less, and C2 removes an allocation at one call site and not at another, so a compiled figure
// moves with what was inlined; the interpreter's is the most any caller's call allocates, the same on every run. On
// its own task so that the rest of the suite keeps the JIT; `test` runs it.
val parseAllocation = tasks.register<Test>("parseAllocation") {
    description = "Measures what each parse allocates, in the interpreter, against the figures the README states."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("*ParseAllocationTest") }
    // The figures are of one object layout, the one every JDK from 21 to 26 has by default: from 27 the default is
    // compact object headers, which 21 does not know of, so the flag is ignored there, and 24 takes only once
    // experimental options are unlocked.
    jvmArgs(
        "-Xint", "-XX:+IgnoreUnrecognizedVMOptions", "-XX:+UnlockExperimentalVMOptions",
        "-XX:-UseCompactObjectHeaders"
    )
}

// The texts and the octets at and past a maximum, of up to 128 MiB and their text, which the hub's suite cannot hold: on
// a task of their own, so that the rest of the suite keeps the default heap and these have the one they need.
val maximumLength = tasks.register<Test>("maximumLength") {
    description = "Reads and writes the texts and the octets at and past each maximum of length."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("*MaximumLengthTest") }
    maxHeapSize = "1536m"
}

tasks.test {
    filter {
        excludeTestsMatching("*ParseAllocationTest")
        excludeTestsMatching("*MaximumLengthTest")
    }
    dependsOn(parseAllocation, maximumLength)
}

// Each jar is redistributed on its own, the sources and the Javadoc too, so each carries the terms it is under.
tasks.withType<Jar> {
    metaInf {
        from("LICENSE", "NOTICE")
    }
}

// Maven Central takes a release as one archive laid out as a Maven repository, uploaded whole. This directory is that
// layout, so the release is published here and zipped rather than sent to a remote repository.
val centralStaging = layout.buildDirectory.dir("central-staging")

publishing {
    repositories {
        maven {
            name = "centralStaging"
            url = uri(centralStaging)
        }
    }
    publications {
        create<MavenPublication>("mavenJava") {
            from(components["java"])
            pom {
                name.set(project.name)
                description.set(
                    "An implementation of the base encodings of RFC 4648: base64, base64url, base32 and base16"
                )
                url.set("https://ltr8.io/bytes/java/")
                licenses {
                    license {
                        name.set("The Apache License, Version 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
                developers {
                    developer {
                        name.set("David Ryan")
                        email.set("oobles@users.noreply.github.com")
                        organization.set("Litterat Pty Ltd")
                        organizationUrl.set("https://litterat.io/")
                    }
                }
                scm {
                    url.set("https://github.com/ltr8-io/ltr8-bytes-java")
                    connection.set("scm:git:https://github.com/ltr8-io/ltr8-bytes-java.git")
                    developerConnection.set("scm:git:ssh://git@github.com/ltr8-io/ltr8-bytes-java.git")
                }
                // The project's hub takes the issues of every port, so that a report is answered in each.
                issueManagement {
                    system.set("GitHub")
                    url.set("https://github.com/ltr8-io/ltr8-bytes/issues")
                }
            }
        }
    }
}

signing {
    // A key passed as a property (ORG_GRADLE_PROJECT_signingKey, ascii-armoured) serves a machine with no keyring;
    // without one the signer is the gpg on the path, so a private key need not leave its keyring.
    val signingKey = providers.gradleProperty("signingKey")
    if (signingKey.isPresent) {
        // A key with no passphrase is given the empty one: Gradle configures no signer at all for a null.
        useInMemoryPgpKeys(signingKey.get(), providers.gradleProperty("signingPassword").getOrElse(""))
    } else {
        useGpgCmd()
    }
    sign(publishing.publications["mavenJava"])
}

// Only Maven Central asks for signatures. Signing whenever a publication is published would make
// `publishToMavenLocal` need a key, on a contributor's machine and in CI.
tasks.withType<Sign>().configureEach {
    onlyIf("only the bundle for Maven Central is signed") { gradle.taskGraph.hasTask(":centralBundle") }
}

val emptyCentralStaging = tasks.register<Delete>("emptyCentralStaging") {
    delete(centralStaging)
}

// The bundle is everything in the directory, so a version published there earlier would ride along with this one.
tasks.named("publishMavenJavaPublicationToCentralStagingRepository") {
    dependsOn(emptyCentralStaging)
}

tasks.register<Zip>("centralBundle") {
    group = "publishing"
    description = "Builds the signed archive of this version that Maven Central takes as an upload."
    dependsOn("publishMavenJavaPublicationToCentralStagingRepository")
    from(centralStaging)
    // The index of a repository's versions, which Maven Central keeps itself.
    exclude("**/maven-metadata.xml*")
    destinationDirectory.set(layout.buildDirectory.dir("central"))
    archiveClassifier.set("central-bundle")
}

// Maven Central refuses a snapshot only once it is uploaded. Refusing here, before any task runs, keeps a signature
// from being made over a version that is not a release.
gradle.taskGraph.whenReady {
    if (hasTask(":centralBundle") && version.toString().endsWith("-SNAPSHOT")) {
        throw GradleException("$version is a snapshot: Maven Central takes releases only")
    }
}
