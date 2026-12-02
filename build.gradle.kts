plugins {
    java
    `maven-publish`
}

group = "fr.vorace"
version = providers.gradleProperty("version").get()
val paperApi = providers.gradleProperty("paperApi").get()

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.extendedclip.com/releases/") // PlaceholderAPI (facultatif au lancement)
}

// Copies de compilation des quelques classes internes de Paper utilisées (hébergement sur le port du jeu).
// Elles ne sont PAS mises dans le .jar : au lancement ce sont les vraies classes du serveur qui servent.
val stubs: SourceSet by sourceSets.creating

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApi")
    compileOnly("me.clip:placeholderapi:2.11.6")
    compileOnly("io.netty:netty-transport:4.1.97.Final")
    compileOnly("io.netty:netty-buffer:4.1.97.Final")
    compileOnly(stubs.output)
    "stubsCompileOnly"("io.netty:netty-transport:4.1.97.Final")
    "stubsCompileOnly"("net.kyori:adventure-key:4.17.0")

    testImplementation("io.papermc.paper:paper-api:$paperApi")
    testImplementation("io.netty:netty-transport:4.1.97.Final")
    testImplementation("io.netty:netty-buffer:4.1.97.Final")
    testImplementation(stubs.output)
}

java {
    // JDK 25 pour pouvoir lire l'API de Paper 26.x ; le code produit reste compatible Java 21 (release = 21)
    // (-Pjdk=21 pour JitPack, qui n'a pas forcément Java 25 : suffisant pour l'API 1.21.x)
    toolchain.languageVersion = JavaLanguageVersion.of(providers.gradleProperty("jdk").orElse("25").get().toInt())
    withSourcesJar()
    // l'API 26.x se déclare « Java 25 » : on l'accepte quand même pour vérifier la compatibilité
    disableAutoTargetJvm()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21
    options.compilerArgs.add("-Xlint:deprecation")
}

tasks.processResources {
    val v = project.version.toString()
    inputs.property("version", v)
    filesMatching("plugin.yml") { expand("version" to v) }
}

// Les tests sont des programmes simples lancés par la tâche "tests" (pas JUnit)
tasks.test {
    enabled = false
}

tasks.jar {
    archiveFileName = "Vorace-${project.version}.jar"
}

// les sources (pour JitPack) hors de build/libs, pour ne pas les confondre avec le plugin
tasks.named<Jar>("sourcesJar") {
    destinationDirectory = layout.buildDirectory.dir("sources")
}

// Tests sans serveur (fusion des packs, hébergement HTTP) : ./gradlew tests
tasks.register<JavaExec>("tests") {
    group = "verification"
    description = "Lance les tests de fusion et d'hébergement"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "fr.vorace.Tests"
}

// Dépendance pour les autres plugins (via JitPack) :
//   repositories { maven("https://jitpack.io") }
//   dependencies { compileOnly("com.github.VoracePlugin:vorace-core:<version>") }
publishing {
    publications {
        create<MavenPublication>("vorace") {
            groupId = "com.github.VoracePlugin"
            artifactId = "vorace-core"
            from(components["java"])
            pom {
                name = "Vorace"
                description = "Plugin Paper libre : packs, objets, meubles, blocs, glyphes, modèles animés, couche paquets"
                url = "https://github.com/VoracePlugin/vorace-core"
                licenses { license { name = "MIT"; url = "https://opensource.org/licenses/MIT" } }
            }
        }
    }
}

// ---- Tests « joueur » (couche 1 du testeur de Babel) : MockBukkit + JUnit, « gradle testsJoueur ».
// Ce qu'un joueur basique fait et qui ne doit jamais rater. Un échec n'arrête pas la compilation : le bilan est lu à part.
val joueur: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations[joueur.implementationConfigurationName].extendsFrom(configurations.compileOnly.get())
dependencies {
    "joueurImplementation"("org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.43.1")
    "joueurImplementation"("org.junit.jupiter:junit-jupiter:5.11.4")
    "joueurRuntimeOnly"("org.junit.platform:junit-platform-launcher:1.11.4")
    "joueurImplementation"("org.xerial:sqlite-jdbc:3.46.1.3")
}
// MockBukkit fait une sous-classe de la classe principale du plugin : elle ne doit pas être « final ». On en pose une copie
// sans « final » devant le reste, pour les tests seulement (le jar livré ne change pas).
val classesDefinalisees = layout.buildDirectory.dir("classes-joueur-definalisees")
val dossiersMain = sourceSets.main.get().output.classesDirs
val pluginYml = file("src/main/resources/plugin.yml")
val classpathCompile = configurations.compileClasspath
fun definaliserOctets(b: ByteArray, nom: String): ByteArray {
        fun u2(i: Int) = ((b[i].toInt() and 0xff) shl 8) or (b[i + 1].toInt() and 0xff)
        val n = u2(8)
        var i = 10
        var k = 1
        while (k < n) {
            val tag = b[i].toInt() and 0xff
            i += 1
            when (tag) {
                1 -> i += 2 + u2(i)
                3, 4, 9, 10, 11, 12, 17, 18 -> i += 4
                5, 6 -> { i += 8; k++ }
                7, 8, 16, 19, 20 -> i += 2
                15 -> i += 3
                else -> throw GradleException("classe $nom illisible (tag $tag)")
            }
            k++
        }
        b[i + 1] = (b[i + 1].toInt() and 0xef).toByte()   // ACC_FINAL (0x0010) retiré
        return b
}
val definaliser by tasks.registering {
    dependsOn(tasks.named("classes"))
    outputs.dir(classesDefinalisees)
    doLast {
        val nom = pluginYml.readLines().first { it.startsWith("main:") }.substringAfter(":").trim().trim('"', '\'')
        val classes = mutableMapOf<String, ByteArray>()
        val chemin = nom.replace('.', '/') + ".class"
        classes[chemin] = dossiersMain.files.map { File(it, chemin) }.first { it.exists() }.readBytes()
        // Vorace (vorace-item, vorace-mob en dépendent) : sa classe principale aussi, prise dans son jar
        for (jar in classpathCompile.get().files.filter { it.name.endsWith(".jar") }) {
            java.util.zip.ZipFile(jar).use { z ->
                z.getEntry("fr/vorace/Vorace.class")?.let { e -> classes["fr/vorace/Vorace.class"] = z.getInputStream(e).readBytes() }
            }
        }
        for ((c, octets) in classes) {
            val cible = classesDefinalisees.get().file(c).asFile
            cible.parentFile.mkdirs()
            cible.writeBytes(definaliserOctets(octets, c))
        }
    }
}
tasks.register<Test>("testsJoueur") {
    dependsOn(definaliser)
    group = "verification"
    description = "Tests joueur (MockBukkit) : ce qu'un joueur basique fait et qui ne doit jamais rater"
    testClassesDirs = joueur.output.classesDirs
    classpath = files(classesDefinalisees) + joueur.runtimeClasspath
    useJUnitPlatform()
    ignoreFailures = true
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
