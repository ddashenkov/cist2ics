plugins {
    java
    id("org.springframework.boot") version "3.5.16"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.ddashekov"
version = "1.0"
description = "cist2ics"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.mnode.ical4j:ical4j:4.2.0")
    implementation("org.apache.commons:commons-csv:1.12.0")
    implementation("com.github.ben-manes.caffeine:caffeine")

    testImplementation("org.assertj:assertj-core:3.26.3")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}

tasks.bootBuildImage {
    // The buildpack memory calculator reserves 1 MiB of stack for each thread. Its default of 250 does not fit in 512 MiB.
    environment.put("BPE_OVERRIDE_BPL_JVM_THREAD_COUNT", "25")
}
