package io.repaint.rangeresolver.bld;

import io.repaint.rangeresolver.lang.DependencyPatchWriter;
import java.io.File;
import java.util.Map;
import rife.bld.BaseProject;
import rife.bld.BuildExecutor;
import rife.bld.CommandDefinition;
import rife.bld.CommandHelp;

/// The `bld.deps` commands, for any [BaseProject] to implement.
///
/// bld only finds annotated build commands on the build class and its superclasses, never on
/// interfaces, so [#registerDepsCommands] adds them to the project's [BuildExecutor#buildCommands]
/// instead. [DepsBasedProject] and [DepsBasedWebProject] call it from their constructors; a build
/// extending another project class can implement this interface and do the same:
///
/// ```java
/// public class ExampleBuild extends SomeProject implements DepsBuildCommands {
///     public ExampleBuild() {
///         registerDepsCommands();
///         // ...
///     }
/// }
/// ```
///
/// Override [#configureResolveDeps] or [#configureVerifyDeps] to change how the operations
/// run. If `resolve-deps` is configured not to lock, `lock-deps` accepts its results.
public interface DepsBuildCommands {

    /// The project's build commands, as [BuildExecutor#buildCommands] returns them.
    Map<String, CommandDefinition> buildCommands();

    /// Downloads the project's dependencies, as [BaseProject#download] does.
    void download() throws Exception;

    /// Removes the project's unused dependencies, as [BaseProject#purge] does.
    void purge() throws Exception;

    /// Adds `resolve-deps`, `lock-deps`, `verify-deps` and `update-lower-bounds` to the project's
    /// build commands. A command the project already declares with [rife.bld.BuildCommand] is kept.
    ///
    /// Also sets a property for each version recorded in `bld.deps`, such as `guava.version`, which the build can
    /// read with [BuildExecutor#property] or [System#getProperty]. Properties that are already set are kept.
    default void registerDepsCommands() {
        BldDeps.loadProperties(depsProject().properties());

        var commands = buildCommands();
        commands.putIfAbsent(
                "resolve-deps", command("Resolves bld.deps, locks the results and downloads them", this::resolveDeps));
        commands.putIfAbsent("lock-deps", command("Locks the resolved versions in bld.deps", this::lockDeps));
        commands.putIfAbsent(
                "verify-deps", command("Verifies all dependencies are declared in bld.deps", this::verifyDeps));
        commands.putIfAbsent(
                "update-lower-bounds",
                command(
                        "Raises the lower bound of each range in bld.deps to its recorded version",
                        this::updateLowerBounds));
    }

    /// Resolves `bld.deps` with the operation [#configureResolveDeps] sets up, then downloads the
    /// results and purges what is no longer used.
    default void resolveDeps() throws Exception {
        var operation = new BldResolveDepsOperation()
                .fromProject(depsProject())
                .patchDirectory(depsPatchDirectory())
                .patchAuthor(depsPatchAuthor());
        configureResolveDeps(operation);
        operation.execute();
        BldDeps.loadProperties(depsProject().properties());
        download();
        purge();
    }

    /// Moves every `resolved` record in `bld.deps` to `locked`.
    default void lockDeps() throws Exception {
        new BldLockDepsOperation()
                .patchDirectory(depsPatchDirectory())
                .patchAuthor(depsPatchAuthor())
                .execute();
    }

    /// Checks every dependency is declared in `bld.deps`, with the operation [#configureVerifyDeps]
    /// sets up.
    default void verifyDeps() throws Exception {
        var operation = new BldVerifyDepsOperation().fromProject(depsProject());
        configureVerifyDeps(operation);
        operation.execute();
    }

    /// Raises the lower bound of each range in `bld.deps` to the version recorded for it.
    default void updateLowerBounds() throws Exception {
        new BldUpdateLowerBoundsOperation()
                .patchDirectory(depsPatchDirectory())
                .patchAuthor(depsPatchAuthor())
                .execute();
    }

    /// The author of the patches written to [#depsPatchDirectory], as `Name <email>`. By default,
    /// the `depsPatchAuthor` property, as with `./bld -DdepsPatchAuthor='Jo <jo@example.com>'`, or
    /// `Range Resolver <rangeresolver@repaint.io>` if it is not set.
    default String depsPatchAuthor() {
        return depsProject().property("depsPatchAuthor", DependencyPatchWriter.DEFAULT_AUTHOR);
    }

    /// The directory `resolve-deps`, `lock-deps` and `update-lower-bounds` write the changes they
    /// make to `bld.deps` to, as git patches, one for each artifact; `null` writes none. By default,
    /// `build/deps-patches` when the `writeDepsPatches` property is `true`, as with
    /// `./bld -DwriteDepsPatches=true resolve-deps`, and `null` otherwise.
    default File depsPatchDirectory() {
        var project = depsProject();
        return Boolean.parseBoolean(project.property("writeDepsPatches", "false"))
                ? new File(project.buildDirectory(), "deps-patches")
                : null;
    }

    /// Configures the operation run by `resolve-deps`. By default, only the records of dependencies
    /// the project uses are kept, and every resolution is locked.
    default void configureResolveDeps(BldResolveDepsOperation operation) {
        operation.filterUsed(true).lockDeps(true);
    }

    /// Configures the operation run by `verify-deps`. By default, undeclared dependencies fail the
    /// build.
    default void configureVerifyDeps(BldVerifyDepsOperation operation) {
        operation.strict(true);
    }

    private static CommandDefinition command(String summary, CommandDefinition action) {
        return new CommandDefinition() {
            @Override
            public void execute() throws Throwable {
                action.execute();
            }

            @Override
            public CommandHelp getHelp() {
                return new CommandHelp() {
                    @Override
                    public String getSummary() {
                        return summary;
                    }
                };
            }
        };
    }

    private BaseProject depsProject() {
        if (this instanceof BaseProject project) {
            return project;
        }
        throw new IllegalStateException(
                getClass().getName() + " implements DepsBuildCommands but is not a bld BaseProject");
    }
}
