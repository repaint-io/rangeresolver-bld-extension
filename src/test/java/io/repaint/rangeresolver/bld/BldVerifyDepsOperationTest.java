package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.TestScripts.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNoException;

import dev.zazr.collection.HashMap;
import java.io.File;
import java.util.List;
import org.junit.jupiter.api.Test;
import rife.bld.BaseProject;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Scope;
import rife.bld.dependencies.Version;
import rife.bld.dependencies.VersionNumber;

public class BldVerifyDepsOperationTest {

    private static Dependency dependency(String group, String artifact, String version) {
        return new Dependency(group, artifact, Version.parse(version));
    }

    private static BaseProject project(Dependency... compile) {
        var project = new BaseProject() {
            {
                name = "test";
            }
        };
        for (var dependency : compile) {
            project.scope(Scope.compile).include(dependency);
        }
        return project;
    }

    @Test
    public void resolvedLockedAndDeprecatedDependenciesAreDeclared() {
        var project = project(
                dependency("com.example", "resolved", "1.0.0"),
                dependency("com.example", "locked", "1.0.0"),
                dependency("com.example", "deprecated", "1.0.0"));
        var declared = BldDeps.usableResolutions(parse(
                "resolved com.example:resolved:1.0.0;",
                "locked com.example:locked:1.0.0;",
                "deprecated com.example:deprecated:1.0.0;"));

        assertThat(BldVerifyDepsOperation.undeclaredDependencies(project, declared))
                .isEmpty();
    }

    @Test
    public void blacklistedAndMissingDependenciesAreUndeclared() {
        var project = project(dependency("com.example", "missing", "1.0.0"), dependency("com.example", "bad", "1.0.0"));
        var declared = BldDeps.usableResolutions(parse("blacklisted com.example:bad:1.0.0;"));

        assertThat(BldVerifyDepsOperation.undeclaredDependencies(project, declared))
                .extracting(Dependency::artifactId)
                .containsExactly("bad", "missing");
    }

    @Test
    public void dependenciesInEveryScopeAreCheckedOnce() {
        var project = project(dependency("com.example", "a", "1.0.0"));
        project.scope(Scope.test).include(dependency("com.example", "b", "1.0.0"));
        project.scope(Scope.runtime).include(dependency("com.example", "a", "1.0.0"));

        assertThat(BldVerifyDepsOperation.undeclaredDependencies(project, HashMap.empty()))
                .extracting(Dependency::artifactId)
                .containsExactly("a", "b");
    }

    @Test
    public void exampleScriptResolvesUpToTheNextMajorVersion() {
        var script = BldVerifyDepsOperation.exampleScript(
                List.of(dependency("com.example", "a", "1.2.3"), dependency("com.example", "b", "0.9")));

        assertThat(script).isEqualTo("""
            resolve highest com.example:a:[1.2.3,2.0.0);
            resolve highest com.example:b:[0.9,1.0.0);
            """);
    }

    @Test
    public void unknownVersionsAreLeftOpenEnded() {
        assertThat(BldVerifyDepsOperation.upperRange(VersionNumber.UNKNOWN)).isEqualTo("[0,)");
    }

    @Test
    public void strictVerificationFailsOnUndeclaredDependencies() {
        var operation = new BldVerifyDepsOperation().fromProject(project(dependency("com.example", "a", "1.0.0")));

        assertThatIllegalStateException()
                .isThrownBy(() -> operation.verify(new File("bld.deps"), HashMap.empty()))
                .withMessageContaining("bld.deps");
    }

    @Test
    public void lenientVerificationOnlyReports() {
        var operation = new BldVerifyDepsOperation()
                .fromProject(project(dependency("com.example", "a", "1.0.0")))
                .strict(false);

        assertThatNoException().isThrownBy(() -> operation.verify(new File("bld.deps"), HashMap.empty()));
    }
}
