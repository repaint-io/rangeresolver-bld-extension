package io.repaint.rangeresolver.bld;

import static java.util.stream.Collectors.joining;

import dev.zazr.collection.HashMap;
import dev.zazr.collection.Map;
import io.repaint.rangeresolver.api.Resolved;
import java.io.File;
import java.util.List;
import java.util.TreeMap;
import rife.bld.BaseProject;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Version;
import rife.bld.dependencies.VersionNumber;
import rife.bld.operations.AbstractOperation;

/**
 * Checks that every dependency of the project is declared in the deps file, the bld counterpart of the
 * Maven plugin's verify goal. A dependency is declared when it is resolved, locked or deprecated, that
 * is, when {@link BldDeps#dep} would accept it. Undeclared dependencies are reported along with a
 * script that can be added to the deps file to declare them.
 */
public class BldVerifyDepsOperation extends AbstractOperation<BldVerifyDepsOperation> {

    private BaseProject project;
    private boolean strict = true;

    public BldVerifyDepsOperation fromProject(BaseProject project) {
        this.project = project;
        return this;
    }

    /**
     * Whether undeclared dependencies fail the operation, or are only reported. Defaults to true.
     */
    public BldVerifyDepsOperation strict(boolean strict) {
        this.strict = strict;
        return this;
    }

    @Override
    public void execute() throws Exception {
        var deps = BldDeps.getDepsFile();
        verify(deps, declaredDependencies(deps));
    }

    void verify(File deps, Map<String, Resolved> declared) {
        var undeclared = undeclaredDependencies(project, declared);
        if (undeclared.isEmpty()) {
            System.out.println("All dependencies are declared in " + deps.getName() + ".");
            return;
        }

        System.err.println("Undeclared dependencies found in " + project.name());
        for (var dependency : undeclared) {
            System.err.println("Undeclared dependency: " + dependency);
        }
        System.err.printf(
                "Add the following script to the file %s:%n%n%s%n", deps.getPath(), exampleScript(undeclared));

        if (strict) {
            throw new IllegalStateException("Undeclared dependencies in " + deps.getPath());
        }
    }

    private static Map<String, Resolved> declaredDependencies(File deps) {
        return deps.exists() ? BldDeps.usableResolutions(BldDeps.rangeResolver(deps)) : HashMap.empty();
    }

    /**
     * The project's dependencies, across all scopes, that aren't declared, ordered by key.
     */
    static List<Dependency> undeclaredDependencies(BaseProject project, Map<String, Resolved> declared) {
        var undeclared = new TreeMap<String, Dependency>();
        for (var scope : project.dependencies().keySet()) {
            for (var dependency : project.dependencies().scope(scope)) {
                var key = key(dependency);
                if (!declared.containsKey(key)) {
                    undeclared.putIfAbsent(key, dependency);
                }
            }
        }
        return List.copyOf(undeclared.values());
    }

    static String exampleScript(List<Dependency> dependencies) {
        return dependencies.stream()
                .map(dependency ->
                        "resolve highest %s:%s;".formatted(key(dependency), upperRange(dependency.version())))
                .collect(joining("\n", "", "\n"));
    }

    /**
     * Expands a version to a range up to, but excluding, the next major version. Versions that are
     * already ranges are kept, and versions without a major number are left open ended.
     */
    static String upperRange(Version version) {
        if (version == null || VersionNumber.UNKNOWN.equals(version)) {
            return "[0,)";
        }
        var text = version.toString();
        if (text.startsWith("[") || text.startsWith("(")) {
            return text;
        }
        if (version instanceof VersionNumber number) {
            return "[%s,%d.0.0)".formatted(text, number.majorInt() + 1);
        }
        return "[%s,)".formatted(text);
    }

    private static String key(Dependency dependency) {
        return "%s:%s".formatted(dependency.groupId(), dependency.artifactId());
    }
}
