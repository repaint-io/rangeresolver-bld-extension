package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.TestScripts.parse;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import rife.bld.BaseProject;
import rife.bld.BuildCommand;
import rife.bld.Project;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Scope;
import rife.bld.dependencies.Version;

public class DepsBasedProjectTest {

    @Test
    public void depsCommandsAreAvailableToSubclasses() {
        var project = new DepsBasedProject() {};

        assertThat(project.buildCommands())
                .containsKeys("resolve-deps", "lock-deps", "verify-deps", "update-lower-bounds");
    }

    @Test
    public void versionsFromBldDepsAreAvailableAsPropertiesOnceCommandsAreRegistered() {
        // The extension's own bld.deps, as the tests run from its directory.
        var project = new DepsBasedProject() {};

        assertThat(project.property("slf4j-simple.version")).isNotBlank();
        assertThat(System.getProperty("slf4j-simple.version")).isEqualTo(project.property("slf4j-simple.version"));
    }

    @Test
    public void depsCommandsAreAvailableToWebSubclasses() {
        var project = new DepsBasedWebProject() {};

        assertThat(project.buildCommands())
                .containsKeys("resolve-deps", "lock-deps", "verify-deps", "update-lower-bounds", "war", "uberjar");
    }

    @Test
    public void depsCommandsAreRegisteredByAnyImplementingProject() {
        class InterfaceOnly extends Project implements DepsBuildCommands {
            InterfaceOnly() {
                registerDepsCommands();
            }
        }

        var commands = new InterfaceOnly().buildCommands();

        assertThat(commands).containsKeys("resolve-deps", "lock-deps", "verify-deps", "update-lower-bounds");
        assertThat(commands.get("lock-deps").getHelp().getSummary())
                .isEqualTo("Locks the resolved versions in bld.deps");
    }

    @Test
    public void annotatedCommandsOfTheSameNameAreKept() {
        class CustomVerify extends DepsBasedProject {
            @BuildCommand(value = "verify-deps", summary = "Custom")
            public void customVerify() {}
        }

        var commands = new CustomVerify().buildCommands();

        assertThat(commands.get("verify-deps").getHelp().getSummary()).isEqualTo("Custom");
        assertThat(commands).containsKeys("resolve-deps", "lock-deps");
    }

    @Test
    public void resolutionsAreAppliedToTheProjectsDependencies() {
        var project = new BaseProject();
        project.scope(Scope.compile)
                .include(new Dependency("com.example", "a", Version.parse("1.0.0"), "jdk", "jar"))
                .include(new Dependency("com.example", "untouched", Version.parse("1.0.0")));
        project.scope(Scope.test).include(new Dependency("com.example", "b", Version.parse("1.0.0")));

        BldResolveDepsOperation.applyResolutions(
                project,
                BldDeps.usableResolutions(parse("locked com.example:a:1.1.0;", "resolved com.example:b:2.0.0;")));

        assertThat(project.scope(Scope.compile))
                .extracting(Dependency::toString)
                .containsExactlyInAnyOrder("com.example:a:1.1.0:jdk", "com.example:untouched:1.0.0");
        assertThat(project.scope(Scope.test)).extracting(Dependency::toString).containsExactly("com.example:b:2.0.0");
    }
}
