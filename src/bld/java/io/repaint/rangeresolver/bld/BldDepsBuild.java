package io.repaint.rangeresolver.bld;

import static rife.bld.dependencies.Repository.*;
import static rife.bld.dependencies.Scope.*;

import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import rife.bld.BaseProject;
import rife.bld.BuildCommand;
import rife.bld.Project;
import rife.bld.dependencies.VersionNumber;
import rife.bld.extension.GeneratedVersionOperation;
import rife.bld.publish.PublishDeveloper;
import rife.bld.publish.PublishLicense;
import rife.bld.publish.PublishScm;

public class BldDepsBuild extends Project {
    private static final String GROUP_ID = "io.repaint";
    private static final String ARTIFACT_ID = "rangeresolver-bld";
    private static final String GITHUB_REPO = "repaint-io/" + ARTIFACT_ID;

    public BldDepsBuild() {
        pkg = "io.repaint.rangeresolver.bld";
        name = "BldDeps";
        archiveBaseName = ARTIFACT_ID;
        // Releases pass the version computed by semverbot: ./bld
        // -Drelease.version=1.2.3 publish
        version = VersionNumber.parse(property("release.version", "1.0.0-SNAPSHOT"));

        downloadSources = true;
        repositories = List.of(MAVEN_LOCAL, MAVEN_CENTRAL, RIFE2_RELEASES);

        scope(compile)
                // Pinned to a release; switch to a SNAPSHOT to build against unreleased changes
                .include(dependency("io.repaint:io.repaint.rangeresolver:1.3.0"))
                // rangeresolver marks Maven Resolver as provided, expecting Maven to supply it
                // at runtime
                .include(dependency("org.apache.maven:maven-resolver-provider:3.10.3"))
                .include(dependency("org.apache.maven.resolver:maven-resolver-connector-basic:2.0.27"))
                .include(dependency("org.apache.maven.resolver:maven-resolver-transport-apache:2.0.27"))
                .include(dependency("org.apache.maven.resolver:maven-resolver-transport-file:2.0.27"))
                .include(dependency("com.uwyn.rife2:bld:3.0.1"));

        scope(runtime).include(dependency("org.slf4j:slf4j-simple:2.0.20"));

        scope(test)
                .include(dependency("org.junit.jupiter", "junit-jupiter", version(6, 1, 3)))
                .include(dependency("org.junit.platform", "junit-platform-console-standalone", version(6, 1, 3)))
                .include(dependency("org.assertj:assertj-core:4.0.0-M1"));

        // Publishing settings are read from ~/.bld/bld.properties, local.properties, -D
        // options
        // or environment variables:
        // central.username / CENTRAL_USERNAME Central Portal user token name
        // central.password / CENTRAL_PASSWORD Central Portal user token password
        // sign.key / SIGN_KEY gpg key id (the release task defaults it)
        // sign.passphrase / SIGN_PASSPHRASE optional, otherwise gpg-agent must have it
        // cached
        var centralUser = firstProperty("central.username", "CENTRAL_USERNAME");
        var centralPassword = firstProperty("central.password", "CENTRAL_PASSWORD");
        publishOperation()
                .repository(
                        version.isSnapshot()
                                ? CENTRAL_SNAPSHOTS.withCredentials(centralUser, centralPassword)
                                : CENTRAL_RELEASES.withCredentials(centralUser, centralPassword))
                .info()
                .groupId(GROUP_ID)
                .artifactId(ARTIFACT_ID)
                .name(ARTIFACT_ID)
                .description("bld extension for resolving dependency version ranges with rangeresolver")
                .url("https://github.com/" + GITHUB_REPO)
                .developer(new PublishDeveloper()
                        .id("talios")
                        .name("Mark Derricutt")
                        .email("mark@talios.com"))
                .license(new PublishLicense()
                        .name("The Apache Software License, Version 2.0")
                        .url("https://www.apache.org/licenses/LICENSE-2.0.txt"))
                .scm(new PublishScm()
                        .connection("scm:git:https://github.com/" + GITHUB_REPO + ".git")
                        .developerConnection("scm:git:git@github.com:" + GITHUB_REPO + ".git")
                        .url("https://github.com/" + GITHUB_REPO))
                .signKey(firstProperty("sign.key", "SIGN_KEY"))
                .signPassphrase(firstProperty("sign.passphrase", "SIGN_PASSPHRASE"));
    }

    private String firstProperty(String... names) {
        for (var name : names) {
            var value = property(name);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    @Override
    public void compile() throws Exception {
        genver();
        super.compile();
    }

    @Override
    public void publish() throws Exception {
        if (!version.isSnapshot()) {
            var info = publishOperation().info();
            var repository = publishOperation().repositories().getFirst();
            if (repository.username() == null || repository.password() == null) {
                throw new IllegalStateException(
                        "Maven Central credentials are not set (central.username / central.password)");
            }
            if (info.signKey() == null) {
                throw new IllegalStateException("Signing key is not set (sign.key)");
            }
        }
        super.publish();
    }

    @BuildCommand(summary = "Generates version class")
    public void genver() throws Exception {
        new GeneratedVersionOperation()
                .fromProject(this)
                .packageName("io.repaint.rangeresolver.bld")
                .execute();
    }

    /// Runs this project's own verify operation against itself. The build is
    /// compiled with only the bld
    /// jars, so the operation is loaded from the freshly compiled classes and the
    /// compile and runtime
    /// classpaths instead.
    @BuildCommand(value = "verify-deps", summary = "Verifies all dependencies are declared in bld.deps")
    public void verifyDeps() throws Exception {
        compile();

        var urls = new ArrayList<URL>();
        urls.add(buildMainDirectory().toURI().toURL());
        for (var jar : compileClasspathJars()) {
            urls.add(jar.toURI().toURL());
        }
        for (var jar : runtimeClasspathJars()) {
            urls.add(jar.toURI().toURL());
        }

        try (var loader =
                new URLClassLoader(urls.toArray(URL[]::new), getClass().getClassLoader())) {
            var operationType = loader.loadClass("io.repaint.rangeresolver.bld.BldVerifyDepsOperation");
            var operation = operationType.getConstructor().newInstance();
            operationType.getMethod("fromProject", BaseProject.class).invoke(operation, this);
            operationType.getMethod("execute").invoke(operation);
        } catch (InvocationTargetException e) {
            switch (e.getCause()) {
                case Exception cause -> throw cause;
                case Error cause -> throw cause;
                case null, default -> throw e;
            }
        }
    }

    public static void main(String[] args) {
        new BldDepsBuild().start(args);
    }
}
