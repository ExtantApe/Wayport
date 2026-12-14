plugins {
    java
}

group = "com.extantape"
version = "0.5.1"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

// The oldest version this supports. It runs on 26.1, 26.2 and 26.3.
val paperApi = "io.papermc.paper:paper-api:26.1.2.build.74-stable"

// The test-only plugin test/api.mjs installs: it calls the API from the console, as another plugin would.
val caller = sourceSets.create("caller") {
    java.setSrcDirs(listOf("test/caller/src"))
    resources.setSrcDirs(emptyList<String>())
}

dependencies {
    compileOnly(paperApi)

    "callerCompileOnly"(paperApi)
    "callerCompileOnly"(sourceSets.main.get().output)

    testImplementation(paperApi)
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("paper-plugin.yml") { expand(props) }
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveBaseName.set("Wayport")
    from("LICENSE")
    from("NOTICE")
}

tasks.register<Jar>("callerJar") {
    description = "Builds the test-only plugin that calls the API in the bot suite."
    archiveFileName.set("ApiCaller.jar")
    destinationDirectory.set(layout.buildDirectory.dir("test-caller"))
    from(caller.output)
    from("test/caller/paper-plugin.yml")
}

tasks.javadoc {
    // The API is the only part other plugins may rely on, so it is the only part documented for them.
    include("com/extantape/wayport/api/**")
    (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:all", true)
    (options as StandardJavadocDocletOptions).addBooleanOption("Werror", true)
}
tasks.check { dependsOn(tasks.javadoc) }
