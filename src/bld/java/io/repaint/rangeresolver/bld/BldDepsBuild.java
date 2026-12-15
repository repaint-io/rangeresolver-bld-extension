package io.repaint.rangeresolver.bld;

import static rife.bld.dependencies.Repository.*;
import static rife.bld.dependencies.Scope.*;

import java.util.List;
import rife.bld.BuildCommand;
import rife.bld.Project;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.VersionGeneric;
import rife.bld.dependencies.VersionNumber;
import rife.bld.extension.ErrorProneOperation;
import rife.bld.extension.GeneratedVersionOperation;
import rife.bld.publish.PublishDeveloper;
import rife.bld.publish.PublishLicense;
import rife.bld.publish.PublishScm;

/// Builds the extension with the released extension's own `bld.deps` commands, so the versions in
/// `bld.deps` are resolved, locked and verified the way the extension's users manage theirs.
public class BldDepsBuild extends Project implements DepsBuildCommands {
    private static final String GROUP_ID = "io.repaint";
    private static final String ARTIFACT_ID = "rangeresolver-bld";
    private static final String GITHUB_REPO = "repaint-io/" + ARTIFACT_ID;

    public BldDepsBuild() {
        registerDepsCommands();

        pkg = "io.repaint.rangeresolver.bld";
        name = "BldDeps";
        archiveBaseName = ARTIFACT_ID;
        // Releases pass the version computed by semverbot: ./bld
        // -Drelease.version=1.2.3 publish
        version = VersionNumber.parse(property("release.version", "1.0.0-SNAPSHOT"));

        downloadSources = true;
        repositories = List.of(MAVEN_LOCAL, MAVEN_CENTRAL, RIFE2_RELEASES);

        // Versions come from bld.deps; `./bld resolve-deps` updates them
        scope(compile)
                .include(dep("io.repaint:io.repaint.rangeresolver"))
                // rangeresolver marks Maven Resolver as provided, expecting Maven to supply it
                // at runtime
                .include(dep("org.apache.maven:maven-resolver-provider"))
                .include(dep("org.apache.maven.resolver:maven-resolver-connector-basic"))
                .include(dep("org.apache.maven.resolver:maven-resolver-transport-apache"))
                .include(dep("org.apache.maven.resolver:maven-resolver-transport-file"))
                .include(dep("com.uwyn.rife2:bld"));

        scope(runtime).include(dep("org.slf4j:slf4j-simple"));

        scope(test)
                .include(dep("org.junit.jupiter:junit-jupiter"))
                .include(dep("org.junit.platform:junit-platform-console-standalone"))
                .include(dep("org.assertj:assertj-core"));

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

    /// The dependency at the version `bld.deps` resolves for it.
    ///
    /// bld 3.0.1 can't fetch a snapshot such as `1.3.1-5-SNAPSHOT`: it names the files by replacing
    /// the whole qualifier, so it looks for `1.3.1-SNAPSHOT`. The extension's own `BldDeps.dep` works
    /// round this from its next release; until this build uses that release, it is done here too, by
    /// giving bld the snapshot as a plain version so it fetches the file `mvn install` put in the
    /// local repository.
    private static Dependency dep(String artifactKey) {
        var dependency = BldDeps.dep(artifactKey);
        var version = dependency.version();
        if (version.isSnapshot() && !version.qualifier().equalsIgnoreCase("SNAPSHOT")) {
            return new Dependency(
                    dependency.groupId(), dependency.artifactId(), new VersionGeneric(version.toString()));
        }
        return dependency;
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

    @BuildCommand(summary = "Compiles the project with Error Prone")
    public void errorprone() throws Exception {
        new ErrorProneOperation().fromProject(this).execute();
    }

    @BuildCommand(summary = "Generates version class")
    public void genver() throws Exception {
        new GeneratedVersionOperation()
                .fromProject(this)
                .packageName("io.repaint.rangeresolver.bld")
                .execute();
    }

    public static void main(String[] args) {
        new BldDepsBuild().start(args);
    }
}
