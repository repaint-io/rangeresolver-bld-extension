package io.repaint.rangeresolver.bld;

import static java.util.function.UnaryOperator.identity;

import dev.zazr.collection.HashMap;
import dev.zazr.collection.List;
import dev.zazr.collection.Map;
import io.repaint.rangeresolver.api.RangeResolver;
import io.repaint.rangeresolver.api.Resolved;
import io.repaint.rangeresolver.lang.RangeResolverProcessor;
import io.repaint.rangeresolver.lang.RepositoryResolver;
import io.repaint.rangeresolver.lang.RepositoryWriter;
import java.io.*;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Version;

public class BldDeps {

    private static final RepositoryResolver repositoryResolver = RepositoryResolver.createRepositoryResolver(
            System.out::println, System.err::println, "build/resolver", "", "", true);

    private static Map<String, Resolved> groupedResolutions = HashMap.empty();

    public static Dependency dep(String groupId, String artifactId) {
        return dep("%s:%s".formatted(groupId, artifactId));
    }

    public static Dependency dep(String artifactKey) {
        loadResolutions();

        return groupedResolutions
                .get(artifactKey)
                .map(resolved ->
                        new Dependency(resolved.group(), resolved.artifact(), Version.parse(resolved.version())))
                .getOrElseThrow(() -> new IllegalArgumentException("Unable to resolve version for " + artifactKey));
    }

    private static void loadResolutions() {
        if (groupedResolutions.isEmpty()) {
            groupedResolutions = usableResolutions(rangeResolver());
        }
    }

    /**
     * The resolutions a build may depend on, keyed by {@code group:artifact}. Blacklisted artifacts are
     * deliberately left out, so depending on one fails.
     */
    static Map<String, Resolved> usableResolutions(RangeResolver rangeResolver) {
        return List.<Resolved>empty()
                .appendAll(rangeResolver.resolved())
                .appendAll(rangeResolver.deprecated())
                .appendAll(rangeResolver.locked())
                .toMap(Resolved::key, identity());
    }

    public static RepositoryResolver repositoryResolver() {
        return repositoryResolver;
    }

    public static RangeResolver rangeResolver() {
        return rangeResolver(getDepsFile());
    }

    static RangeResolver rangeResolver(File deps) {
        System.setProperty("slf4j.internal.verbosity", "WARN");
        try (var reader = new FileReader(deps)) {
            return RangeResolverProcessor.parseRangeResolver(deps.getName(), reader, "", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void writeRangeResolveSource(RangeResolver updated) throws IOException {
        try (var writer = new FileWriter(getDepsFile())) {
            RepositoryWriter.writeRangeResolveSource(updated, writer);
        }
    }

    static File getDepsFile() {
        return depsFile(new File(""));
    }

    /**
     * Prefers {@code bld.deps}, falling back to an existing {@code pom.deps} for projects that haven't
     * renamed it. When neither exists, {@code bld.deps} is the file to create.
     */
    static File depsFile(File directory) {
        var bldDeps = new File(directory.getAbsoluteFile(), "bld.deps");
        var pomDeps = new File(directory.getAbsoluteFile(), "pom.deps");
        return !bldDeps.exists() && pomDeps.exists() ? pomDeps : bldDeps;
    }
}
