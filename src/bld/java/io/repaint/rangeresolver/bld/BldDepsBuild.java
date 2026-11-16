package io.repaint.rangeresolver.bld;

import static rife.bld.dependencies.Repository.*;
import static rife.bld.dependencies.Scope.*;

import java.util.List;
import rife.bld.BuildCommand;
import rife.bld.Project;
import rife.bld.extension.GeneratedVersionOperation;

public class BldDepsBuild extends Project {
    public BldDepsBuild() {
        pkg = "io.repaint.rangeresolver.bld";
        name = "BldDeps";
        version = version(1, 0, 0, "SNAPSHOT");

        downloadSources = true;
        repositories = List.of(MAVEN_LOCAL, MAVEN_CENTRAL, RIFE2_RELEASES);

        scope(compile)
                .include(dependency("io.repaint:io.repaint.rangeresolver:1.2.3"))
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
    }

    @Override
    public void compile() throws Exception {
        genver();
        super.compile();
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
