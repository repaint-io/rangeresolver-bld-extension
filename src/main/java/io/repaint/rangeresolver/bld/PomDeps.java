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

public class PomDeps {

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
            var rangeResolver = rangeResolver();
            var resolutions = List.<Resolved>empty()
                    .appendAll(rangeResolver.resolved())
                    .appendAll(rangeResolver.deprecated())
                    .appendAll(rangeResolver.locked());

            groupedResolutions = resolutions.toMap(Resolved::key, identity());
        }
    }

    public static RepositoryResolver repositoryResolver() {
        return repositoryResolver;
    }

    public static RangeResolver rangeResolver() {
        try {
            System.setProperty("slf4j.internal.verbosity", "WARN");
            var deps = getDepsFile();
            return RangeResolverProcessor.parseRangeResolver(deps.getName(), new FileReader(deps), "", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void writeRangeResolveSource(RangeResolver updated) throws IOException {
        RepositoryWriter.writeRangeResolveSource(updated, new FileWriter(PomDeps.getDepsFile()));
    }

    private static File getDepsFile() {
        File file = new File("bld.deps");
        if (!file.exists()) {
            file = new File("pom.deps");
        }
        return file.getAbsoluteFile();
    }
}
