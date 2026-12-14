package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.BldDeps.*;
import static io.repaint.rangeresolver.bld.GeneratedVersion.PROJECT;
import static io.repaint.rangeresolver.bld.GeneratedVersion.VERSION;
import static java.util.stream.Collectors.joining;

import dev.zazr.collection.List;
import dev.zazr.collection.Map;
import dev.zazr.control.Option.None;
import dev.zazr.control.Option.Some;
import io.repaint.rangeresolver.api.RangeResolver;
import io.repaint.rangeresolver.api.Resolved;
import io.repaint.rangeresolver.lang.RepositoryResolver;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import rife.bld.BaseProject;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Scope;
import rife.bld.dependencies.Version;
import rife.bld.operations.AbstractOperation;

public class BldResolveDepsOperation extends AbstractOperation<BldResolveDepsOperation> {

    static final Path BLD_WRAPPER_PROPERTIES = Path.of("lib", "bld", "bld-wrapper.properties");

    public static final Pattern EXTENSION_PATTERN =
            Pattern.compile("(?<key>[a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+):(?<version>[a-zA-Z0-9.-]+)");

    /// An extension declared without a version, which bld resolves to the latest release itself.
    static final Pattern UNVERSIONED_EXTENSION_PATTERN = Pattern.compile("[a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+");

    private BaseProject project;
    private boolean filterUsed = true;
    private boolean lockDeps = false;
    private OptionalInt cooldownOverride = OptionalInt.empty();
    private File patchDirectory;
    private String patchAuthor;

    public BldResolveDepsOperation fromProject(BaseProject project) {
        this.project = project;
        return this;
    }

    public BldResolveDepsOperation filterUsed(boolean filterUsed) {
        this.filterUsed = filterUsed;
        return this;
    }

    public BldResolveDepsOperation lockDeps(boolean lockDeps) {
        this.lockDeps = lockDeps;
        return this;
    }

    /// Writes the changes made to the deps file as git patches, one for each artifact, to
    /// `patchDirectory`; `null`, the default, writes none.
    public BldResolveDepsOperation patchDirectory(File patchDirectory) {
        this.patchDirectory = patchDirectory;
        return this;
    }

    /// The author of the patches written to [#patchDirectory], as `Name <email>`; `null`, the
    /// default, uses `Range Resolver <rangeresolver@repaint.io>`.
    public BldResolveDepsOperation patchAuthor(String patchAuthor) {
        this.patchAuthor = patchAuthor;
        return this;
    }

    public BldResolveDepsOperation cooldown(int cooldownDays) {
        this.cooldownOverride = OptionalInt.of(cooldownDays);
        return this;
    }

    @Override
    public void execute() throws Exception {
        System.out.println("Resolving dependencies...");

        var repositoryResolver = applyCooldown(repositoryResolver());
        var rangeResolver = rangeResolver();

        var result = repositoryResolver.resolveRanges(rangeResolver, project.pkg(), project.name());
        var used = usedDependencies(project, filterUsed);

        var updated = rangeResolver
                .withBlacklisted(result.blacklisted().filter(used))
                .withDeprecated(result.deprecated().filter(used))
                .withResolved(result.resolved().filter(used))
                .withLocked(result.locked().filter(used));

        if (lockDeps) {
            System.out.println("Locking deps..");
            updated = lock(updated);
        }

        writeRangeResolveSource(updated, getDepsFile(), patchDirectory, patchAuthor);
        writeUpdatedBldWrapperProperties(BLD_WRAPPER_PROPERTIES, updated);
        BldDeps.reload();
        applyResolutions(project, BldDeps.usableResolutions(updated));

        System.out.println("Dependencies resolved.");
    }

    /// Moves the project's dependencies to their new resolutions. The build file read its versions from
    /// `bld.deps` before resolution ran, so without this, commands later in the same run, such as
    /// `download`, would still see the old versions.
    static void applyResolutions(BaseProject project, Map<String, Resolved> resolutions) {
        for (var scope : project.dependencies().keySet()) {
            var dependencies = project.dependencies().scope(scope);
            for (var dependency : java.util.List.copyOf(dependencies)) {
                var key = "%s:%s".formatted(dependency.groupId(), dependency.artifactId());
                if (resolutions.get(key) instanceof Some(var resolved)
                        && !resolved.version().equals(dependency.version().toString())) {
                    dependencies.remove(dependency);
                    dependencies.add(new Dependency(
                            dependency.groupId(),
                            dependency.artifactId(),
                            Version.parse(resolved.version()),
                            dependency.classifier(),
                            dependency.type(),
                            dependency.exclusions(),
                            dependency.parent()));
                }
            }
        }
    }

    RepositoryResolver applyCooldown(RepositoryResolver resolver) {
        return cooldownOverride.isPresent() ? resolver.withCooldownDays(cooldownOverride.getAsInt()) : resolver;
    }

    static RangeResolver lock(RangeResolver resolver) {
        return resolver.withLocked(resolver.locked().appendAll(resolver.resolved()))
                .withResolved(List.empty());
    }

    static void writeUpdatedBldWrapperProperties(Path wrapper, RangeResolver result) throws IOException {
        if (Files.exists(wrapper)) {
            var resolved = BldDeps.usableResolutions(result).mapValues(Resolved::version);

            var lines = stripUpdatedByHeader(Files.readAllLines(wrapper));
            var updated = updateBldWrapperLines(lines, resolved);
            if (!updated.equals(lines)) {
                var output = new ArrayList<String>(updated.size() + 2);
                output.add("#Updated by %s %s".formatted(PROJECT, VERSION));
                output.add("#" + new Date());
                output.addAll(updated);
                Files.write(wrapper, output);
            }
        }
    }

    private static final Pattern UPDATED_BY_HEADER = Pattern.compile("#\\s*Updated by .*");
    private static final Pattern DATE_COMMENT =
            Pattern.compile("#\\w{3} \\w{3} \\d{2} \\d{2}:\\d{2}:\\d{2} \\S+ \\d{4}");

    /// Removes a leading "Updated by" comment, and the timestamp comment following it, written by a
    /// previous run (or by [Properties#store]), so the header doesn't accumulate.
    static java.util.List<String> stripUpdatedByHeader(java.util.List<String> lines) {
        var start = 0;
        while (start < lines.size() && lines.get(start).isBlank()) {
            start++;
        }
        if (start < lines.size()
                && UPDATED_BY_HEADER.matcher(lines.get(start).strip()).matches()) {
            start++;
        }
        if (start < lines.size()
                && DATE_COMMENT.matcher(lines.get(start).strip()).matches()) {
            start++;
        }
        return lines.subList(start, lines.size());
    }

    /// Rewrites only the `bld.extension*` entries, leaving every other line (comments, ordering,
    /// formatting) untouched. [Properties#store] is avoided as it escapes `:` in values.
    static java.util.List<String> updateBldWrapperLines(java.util.List<String> lines, Map<String, String> resolved)
            throws IOException {
        var updated = new ArrayList<String>(lines.size());
        for (String line : lines) {
            var trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                updated.add(line);
                continue;
            }

            var entry = new Properties();
            entry.load(new StringReader(line));
            var key = entry.stringPropertyNames().stream().findFirst();
            if (key.isPresent() && key.get().startsWith("bld.extension")) {
                var value = entry.getProperty(key.get());
                var references = updateExtensionReferences(value, resolved);
                // Keep the line as written unless a version changed, so references without a version
                // (which bld resolves to the latest release itself) never cause a rewrite.
                updated.add(
                        references.equals(normalizeExtensionReferences(value))
                                ? line
                                : "%s=%s".formatted(key.get(), references));
            } else {
                updated.add(line);
            }
        }
        return updated;
    }

    private static String normalizeExtensionReferences(String value) {
        return Arrays.stream(value.split(",")).map(String::strip).collect(joining(","));
    }

    private static String updateExtensionReferences(String value, Map<String, String> resolved) {
        return Arrays.stream(value.split(","))
                .map(String::strip)
                .map(extensionSpec -> updateExtensionReference(extensionSpec, resolved))
                .collect(joining(","));
    }

    private static String updateExtensionReference(String extensionSpec, Map<String, String> resolved) {
        var extension = EXTENSION_PATTERN.matcher(extensionSpec);
        if (extension.matches()) {
            var key = extension.group("key");
            return switch (resolved.get(key)) {
                case Some(var version) -> {
                    System.out.println("Updated bld extension " + key + " to version " + version);
                    yield "%s:%s".formatted(key, version);
                }
                case None() -> extensionSpec;
            };
        }

        if (UNVERSIONED_EXTENSION_PATTERN.matcher(extensionSpec).matches()) {
            System.err.println(unversionedExtensionWarning(extensionSpec, resolved));
        }

        return extensionSpec;
    }

    static String unversionedExtensionWarning(String key, Map<String, String> resolved) {
        var version = resolved.get(key).getOrElse("NNN");
        return ("WARNING: bld extension %s has no version, so bld uses whichever release is latest and it is not"
                        + " updated by rangeresolver; declare it as %s:%s for reproducible builds")
                .formatted(key, key, version);
    }

    static Predicate<Resolved> usedDependencies(BaseProject project, boolean filterUsed) {
        if (!filterUsed) {
            return _ -> true;
        }

        var usedDependencies = new ArrayList<String>();
        for (Scope scope : project.dependencies().keySet()) {
            usedDependencies.addAll(project.dependencies().scope(scope).stream()
                    .map(dep -> "%s:%s".formatted(dep.groupId(), dep.artifactId()))
                    .toList());
        }

        return resolved -> usedDependencies.contains(resolved.key());
    }
}
