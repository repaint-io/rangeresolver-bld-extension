package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.GeneratedVersion.PROJECT;
import static io.repaint.rangeresolver.bld.GeneratedVersion.VERSION;
import static io.repaint.rangeresolver.bld.PomDeps.*;
import static java.util.stream.Collectors.joining;

import dev.zazr.collection.List;
import dev.zazr.collection.Map;
import dev.zazr.control.Option.None;
import dev.zazr.control.Option.Some;
import io.repaint.rangeresolver.api.RangeResolver;
import io.repaint.rangeresolver.api.Resolved;
import io.repaint.rangeresolver.lang.RepositoryResolver;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import rife.bld.BaseProject;
import rife.bld.dependencies.Scope;
import rife.bld.operations.AbstractOperation;

public class PomDepsOperation extends AbstractOperation<PomDepsOperation> {

    public static final Pattern EXTENSION_PATTERN =
            Pattern.compile("(?<key>[a-z0-9.]+:[a-z0-9.]+):(?<version>[a-zA-Z0-9.-]+)");

    private BaseProject project;
    private boolean filterUsed = true;
    private boolean lockDeps = false;
    private OptionalInt cooldownOverride = OptionalInt.empty();

    public PomDepsOperation fromProject(BaseProject project) {
        this.project = project;
        return this;
    }

    public PomDepsOperation filterUsed(boolean filterUsed) {
        this.filterUsed = filterUsed;
        return this;
    }

    public PomDepsOperation lockDeps(boolean lockDeps) {
        this.lockDeps = lockDeps;
        return this;
    }

    public PomDepsOperation cooldown(int cooldownDays) {
        this.cooldownOverride = OptionalInt.of(cooldownDays);
        return this;
    }

    @Override
    public void execute() throws Exception {
        System.out.println("Resolving dependencies...");

        var repositoryResolver = applyCooldown(repositoryResolver());
        var rangeResolver = rangeResolver();

        var result = repositoryResolver.resolveRanges(rangeResolver, project.pkg(), project.name());
        var used = getFilteredPredicate(project, filterUsed);

        var updated = rangeResolver
                .withBlacklisted(result.blacklisted().filter(used))
                .withDeprecated(result.deprecated().filter(used))
                .withResolved(result.resolved().filter(used))
                .withLocked(result.locked().filter(used));

        if (lockDeps) {
            System.out.println("Locking deps..");
            var allLocked = updated.locked().appendAll(updated.resolved());
            updated = updated.withLocked(allLocked).withResolved(List.empty());
        }

        writeRangeResolveSource(updated);
        writeUpdatedBldWrapperProperties(updated);

        System.out.println("Dependencies resolved.");
    }

    RepositoryResolver applyCooldown(RepositoryResolver resolver) {
        return cooldownOverride.isPresent() ? resolver.withCooldownDays(cooldownOverride.getAsInt()) : resolver;
    }

    private static void writeUpdatedBldWrapperProperties(RangeResolver result) throws IOException {
        var wrapper = new File("./lib/bld/bld-wrapper.properties");
        if (wrapper.exists()) {
            var resolved = result.locked()
                    .appendAll(result.resolved())
                    .appendAll(result.deprecated())
                    .appendAll(result.blacklisted())
                    .toMap(Resolved::key, Resolved::version);

            var properties = new Properties();
            properties.load(new FileReader(wrapper));

            for (String key : properties.stringPropertyNames()) {
                if (key.startsWith("bld.extension")) {
                    properties.put(key, updateExtensionReferences(key, properties, resolved));
                }
            }

            properties.store(new FileWriter(wrapper), "Updated by %s %s".formatted(PROJECT, VERSION));
        }
    }

    private static String updateExtensionReferences(String key, Properties properties, Map<String, String> resolved) {
        return Arrays.stream(properties.getProperty(key).split(","))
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

        return extensionSpec;
    }

    private Predicate<Resolved> getFilteredPredicate(BaseProject project, boolean filterUsed) {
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
