package io.repaint.rangeresolver.bld;

import static java.util.Objects.requireNonNull;
import static java.util.function.UnaryOperator.identity;

import dev.zazr.collection.HashMap;
import dev.zazr.collection.HashSet;
import dev.zazr.collection.List;
import dev.zazr.collection.Map;
import dev.zazr.collection.Set;
import dev.zazr.control.Option.None;
import dev.zazr.control.Option.Some;
import io.repaint.rangeresolver.api.RangeResolver;
import io.repaint.rangeresolver.api.Resolved;
import io.repaint.rangeresolver.lang.DependencyPatchWriter;
import io.repaint.rangeresolver.lang.RangeResolverProcessor;
import io.repaint.rangeresolver.lang.RepositoryResolver;
import io.repaint.rangeresolver.lang.RepositoryWriter;
import java.io.*;
import java.nio.file.Files;
import java.time.ZonedDateTime;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Repository;
import rife.bld.dependencies.Version;
import rife.bld.dependencies.VersionGeneric;
import rife.bld.dependencies.VersionNumber;
import rife.ioc.HierarchicalProperties;

public class BldDeps {

    /// Resolves against Maven Central and, like bld itself, RIFE2's repository, besides any repositories
    /// `bld.deps` declares.
    private static final RepositoryResolver repositoryResolver = RepositoryResolver.createRepositoryResolver(
                    System.out::println, System.err::println, "build/resolver", "", "", true)
            .withDefaultRepositories(Repository.RIFE2_RELEASES.location());

    private static Resolutions resolutions;

    /// Each deps file's contents before this bld run first rewrote it, keyed by its absolute path.
    private static final java.util.Map<String, String> runStartSources = new java.util.concurrent.ConcurrentHashMap<>();

    /// The version properties set by [#loadProperties], so they can be told apart from those the user gave.
    private static final java.util.Map<String, String> loadedProperties =
            new java.util.concurrent.ConcurrentHashMap<>();

    /// The usable resolutions from the deps file, keyed by `group:artifact`, and the keys of the
    /// blacklisted artifacts.
    record Resolutions(Map<String, Resolved> usable, Set<String> blacklisted) {
        static final Resolutions NONE = new Resolutions(HashMap.empty(), HashSet.empty());

        static Resolutions of(RangeResolver rangeResolver) {
            return new Resolutions(
                    usableResolutions(rangeResolver),
                    rangeResolver.blacklisted().map(Resolved::key).toSet());
        }
    }

    public static Dependency dep(String groupId, String artifactId) {
        return dep("%s:%s".formatted(groupId, artifactId));
    }

    /// The dependency at the version `bld.deps` resolves for it.
    ///
    /// @throws IllegalArgumentException if `bld.deps` has no usable version for the artifact.
    public static Dependency dep(String artifactKey) {
        return dep(resolutions(), artifactKey, null);
    }

    public static Dependency depOrElse(String groupId, String artifactId, String fallbackVersion) {
        return depOrElse("%s:%s".formatted(groupId, artifactId), fallbackVersion);
    }

    /// The dependency at the version `bld.deps` resolves for it, or at `fallbackVersion` if
    /// `bld.deps` has no record for it yet. This lets a new dependency be declared before it has been
    /// resolved; once `resolve-deps` has run, the resolved version is used.
    ///
    /// @throws IllegalArgumentException if the artifact is blacklisted.
    public static Dependency depOrElse(String artifactKey, String fallbackVersion) {
        return dep(resolutions(), artifactKey, requireNonNull(fallbackVersion, "fallbackVersion"));
    }

    static Dependency dep(Resolutions resolutions, String artifactKey, String fallbackVersion) {
        if (resolutions.blacklisted().contains(artifactKey)) {
            throw new IllegalArgumentException(artifactKey + " is blacklisted");
        }

        return switch (resolutions.usable().get(artifactKey)) {
            case Some(var resolved) ->
                new Dependency(resolved.group(), resolved.artifact(), version(resolved.version()));
            case None()
            when fallbackVersion != null -> {
                System.err.printf(
                        "No version of %s in %s, using %s until it is resolved%n",
                        artifactKey, getDepsFile().getName(), fallbackVersion);
                var parts = artifactKey.split(":");
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Expected group:artifact, not " + artifactKey);
                }
                yield new Dependency(parts[0], parts[1], version(fallbackVersion));
            }
            case None() -> throw new IllegalArgumentException("Unable to resolve version for " + artifactKey);
        };
    }

    /// The version bld should fetch for `version`.
    ///
    /// bld names a snapshot's files by replacing its whole qualifier, so `1.3.1-5-SNAPSHOT` is
    /// looked for as `1.3.1-SNAPSHOT` (or `1.3.1-<timestamp>-<build>`), losing the `5-`. A snapshot
    /// with anything before `SNAPSHOT` in its qualifier is given to bld as a plain version instead,
    /// so it is fetched by its literal name, as `mvn install` puts it in the local repository. Such a
    /// snapshot can then only come from the local repository, not a remote snapshot repository.
    static Version version(String version) {
        var parsed = Version.parse(version);
        if (parsed instanceof VersionNumber number
                && number.isSnapshot()
                && !number.qualifier().equalsIgnoreCase(VersionNumber.SNAPSHOT_QUALIFIER)) {
            return new VersionGeneric(version);
        }
        return parsed;
    }

    /// Forgets the resolutions read from `bld.deps`, so the next lookup reads the file again.
    static void reload() {
        resolutions = null;
    }

    private static Resolutions resolutions() {
        if (resolutions == null) {
            var deps = getDepsFile();
            resolutions = deps.exists() ? Resolutions.of(rangeResolver(deps)) : Resolutions.NONE;
        }
        return resolutions;
    }

    /// Sets a property for the version of each `resolved`, `locked` and `deprecated` record in `bld.deps`, both in
    /// `properties` and as a system property. Each is named `<artifactId>.version`, or by the artifact's alias.
    ///
    /// bld copies the system properties when the project is created, so setting them alone would not make them
    /// available from [rife.bld.BuildExecutor#property].
    static void loadProperties(HierarchicalProperties properties) {
        loadProperties(resolutions(), properties);
    }

    /// A property the user has already set, such as with `-D` or in `local.properties`, is kept.
    static void loadProperties(Resolutions resolutions, HierarchicalProperties properties) {
        var owners = new java.util.HashMap<String, String>();
        for (var resolved : resolutions.usable().values().toList().sortBy(Resolved::key)) {
            var name = resolved.propertyName();
            var owner = owners.putIfAbsent(name, resolved.key());
            if (owner != null) {
                System.err.printf(
                        "Property %s is the version of %s, not %s. Use an alias to give one of them another name%n",
                        name, owner, resolved.key());
                continue;
            }

            if (properties.contains(name) && !properties.getValueString(name).equals(loadedProperties.get(name))) {
                continue;
            }
            loadedProperties.put(name, resolved.version());
            properties.put(name, resolved.version());
            System.setProperty(name, resolved.version());
        }
    }

    /// The resolutions a build may depend on, keyed by `group:artifact`. Blacklisted artifacts are
    /// deliberately left out, so depending on one fails.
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
        if (!deps.exists()) {
            throw new IllegalStateException("No dependency file found at " + deps.getPath());
        }
        System.setProperty("slf4j.internal.verbosity", "WARN");
        try (var reader = new FileReader(deps)) {
            return RangeResolverProcessor.parseRangeResolver(deps.getName(), reader, "", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static void writeRangeResolveSource(RangeResolver updated) throws IOException {
        writeRangeResolveSource(updated, getDepsFile());
    }

    static void writeRangeResolveSource(RangeResolver updated, File deps) throws IOException {
        writeRangeResolveSource(updated, deps, null, null);
    }

    /// Rewrites the deps file from `updated` and, unless `patchDirectory` is `null`, writes the
    /// changes made to it there as git patches, one for each artifact. Patches left there by an
    /// earlier run are removed. The patches are attributed to `patchAuthor`, as `Name <email>`, or to
    /// [DependencyPatchWriter#DEFAULT_AUTHOR] if it is `null`.
    ///
    /// The patches cover every change made to the deps file in this bld run, not just this command's.
    /// Each command replaces the patches the one before it wrote, so diffing from the file as the
    /// previous command left it would lose that command's changes when several, such as
    /// `resolve-deps lock-deps`, run together.
    static void writeRangeResolveSource(RangeResolver updated, File deps, File patchDirectory, String patchAuthor)
            throws IOException {
        if (patchDirectory == null || !deps.exists()) {
            try (var writer = new FileWriter(deps)) {
                RepositoryWriter.writeRangeResolveSource(updated, writer);
            }
            return;
        }

        var originalSource = runStartSource(deps);
        var original = RangeResolverProcessor.parseRangeResolver(deps.getName(), Reader.of(originalSource), "", "");
        try (var writer = new FileWriter(deps)) {
            RepositoryWriter.writeRangeResolveSource(updated, writer);
        }

        var patches = DependencyPatchWriter.writePatches(
                deps.toPath(),
                originalSource,
                original,
                updated,
                patchDirectory.toPath(),
                patchAuthor == null ? DependencyPatchWriter.DEFAULT_AUTHOR : patchAuthor,
                ZonedDateTime.now());
        System.out.printf("Wrote %d dependency patch(es) to %s%n", patches.size(), patchDirectory.getPath());
    }

    /// The deps file's contents before this bld run first rewrote it.
    private static String runStartSource(File deps) throws IOException {
        var key = deps.getAbsoluteFile().toPath().normalize().toString();
        var recorded = runStartSources.get(key);
        if (recorded != null) {
            return recorded;
        }
        var source = Files.readString(deps.toPath());
        runStartSources.put(key, source);
        return source;
    }

    static File getDepsFile() {
        return depsFile(new File(""));
    }

    /// Prefers `bld.deps`, falling back to an existing `pom.deps` for projects that haven't
    /// renamed it. When neither exists, `bld.deps` is the file to create.
    static File depsFile(File directory) {
        var bldDeps = new File(directory.getAbsoluteFile(), "bld.deps");
        var pomDeps = new File(directory.getAbsoluteFile(), "pom.deps");
        return !bldDeps.exists() && pomDeps.exists() ? pomDeps : bldDeps;
    }
}
