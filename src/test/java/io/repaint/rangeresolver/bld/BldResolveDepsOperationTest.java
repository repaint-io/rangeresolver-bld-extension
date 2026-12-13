package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.BldDeps.repositoryResolver;
import static io.repaint.rangeresolver.bld.BldResolveDepsOperation.EXTENSION_PATTERN;
import static io.repaint.rangeresolver.bld.TestScripts.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import dev.zazr.collection.HashMap;
import dev.zazr.control.Option;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.assertj.core.api.Fail;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rife.bld.BaseProject;
import rife.bld.dependencies.Dependency;
import rife.bld.dependencies.Scope;
import rife.bld.dependencies.Version;

public class BldResolveDepsOperationTest {

    @TempDir
    Path directory;

    @Test
    public void keyExtraction() {
        var matcher = EXTENSION_PATTERN.matcher("com.test:test:1.2.3");
        if (matcher.matches()) {
            var key = matcher.group("key");
            assertThat(key).isEqualTo("com.test:test");
        } else {
            Fail.fail();
        }
    }

    @Test
    public void cooldownOverridesRepositoryResolver() {
        var resolver = new BldResolveDepsOperation().cooldown(7).applyCooldown(repositoryResolver());

        assertThat(resolver).extracting("cooldownOverride").isEqualTo(Option.some(Duration.ofDays(7)));
    }

    @Test
    public void zeroCooldownDisablesCooldown() {
        var resolver = new BldResolveDepsOperation().cooldown(0).applyCooldown(repositoryResolver());

        assertThat(resolver).extracting("cooldownOverride").isEqualTo(Option.some(Duration.ZERO));
    }

    @Test
    public void noCooldownLeavesRepositoryResolverUnchanged() {
        var original = repositoryResolver();

        assertThat(new BldResolveDepsOperation().applyCooldown(original)).isSameAs(original);
    }

    @Test
    public void negativeCooldownIsRejected() {
        var operation = new BldResolveDepsOperation().cooldown(-1);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> operation.applyCooldown(repositoryResolver()))
                .withMessageContaining("-1");
    }

    @Test
    public void wrapperExtensionsAreRewrittenWithoutEscaping() throws Exception {
        var lines = List.of(
                "# keep me",
                "bld.downloadLocation=",
                "bld.extensions.deps=io.repaint\\:rangeresolver-bld\\:1.0.0-SNAPSHOT,com.uwyn.rife2:bld-generated-version:0.9.9",
                "bld.version=3.0.1");

        var updated = BldResolveDepsOperation.updateBldWrapperLines(
                lines, HashMap.of("io.repaint:rangeresolver-bld", "1.0.1"));

        assertThat(updated)
                .containsExactly(
                        "# keep me",
                        "bld.downloadLocation=",
                        "bld.extensions.deps=io.repaint:rangeresolver-bld:1.0.1,com.uwyn.rife2:bld-generated-version:0.9.9",
                        "bld.version=3.0.1");
    }

    @Test
    public void previousUpdatedByHeaderIsStripped() {
        var lines = List.of(
                "#Updated by rangeresolver-bld 1.0.0",
                "#Sat Dec 12 10:15:30 NZDT 2026",
                "# keep me",
                "bld.version=3.0.1");

        assertThat(BldResolveDepsOperation.stripUpdatedByHeader(lines))
                .containsExactly("# keep me", "bld.version=3.0.1");
    }

    @Test
    public void headerAfterBlankLinesIsStripped() {
        var lines = List.of(
                "", "#Updated by rangeresolver-bld 1.0.0", "#Sat Dec 12 10:15:30 NZDT 2026", "bld.version=3.0.1");

        assertThat(BldResolveDepsOperation.stripUpdatedByHeader(lines)).containsExactly("bld.version=3.0.1");
    }

    @Test
    public void wrapperIsNotPinnedToBlacklistedVersions() throws Exception {
        var wrapper = directory.resolve("bld-wrapper.properties");
        var original = List.of("bld.extensions=com.example:ext:1.0.0");
        Files.write(wrapper, original);

        BldResolveDepsOperation.writeUpdatedBldWrapperProperties(wrapper, parse("blacklisted com.example:ext:2.0.0;"));

        assertThat(Files.readAllLines(wrapper)).isEqualTo(original);
    }

    @Test
    public void filesWithoutHeaderAreUnchanged() {
        var lines = List.of("# keep me", "bld.version=3.0.1");

        assertThat(BldResolveDepsOperation.stripUpdatedByHeader(lines)).isEqualTo(lines);
    }

    @Test
    public void extensionPatternAcceptsMixedCaseUnderscoresAndQualifiers() {
        var matcher = EXTENSION_PATTERN.matcher("com.Example:my_ext-bld:1.2.3-RC1");

        assertThat(matcher.matches()).isTrue();
        assertThat(matcher.group("key")).isEqualTo("com.Example:my_ext-bld");
        assertThat(matcher.group("version")).isEqualTo("1.2.3-RC1");
    }

    @Test
    public void extensionsWithoutAResolutionAreLeftAlone() throws Exception {
        var lines = List.of("bld.extensions=com.example:other:1.0.0,not-a-coordinate");

        assertThat(BldResolveDepsOperation.updateBldWrapperLines(lines, HashMap.of("com.example:ext", "2.0.0")))
                .containsExactly("bld.extensions=com.example:other:1.0.0,not-a-coordinate");
    }

    @Test
    public void extensionsSeparatedWithSpacesAreUpdated() throws Exception {
        var lines = List.of("bld.extensions.a = com.example:other:1.0.0, com.example:ext:1.0.0");

        assertThat(BldResolveDepsOperation.updateBldWrapperLines(lines, HashMap.of("com.example:ext", "2.0.0")))
                .containsExactly("bld.extensions.a=com.example:other:1.0.0,com.example:ext:2.0.0");
    }

    @Test
    public void lockingMovesResolvedArtifactsToLocked() {
        var locked =
                BldResolveDepsOperation.lock(parse("resolved com.example:a:1.0.0;", "locked com.example:b:2.0.0;"));

        assertThat(locked.resolved().isEmpty()).isTrue();
        assertThat(locked.locked().map(r -> r.key() + ":" + r.version()).asJava())
                .containsExactlyInAnyOrder("com.example:a:1.0.0", "com.example:b:2.0.0");
    }

    @Test
    public void onlyDependenciesUsedByTheProjectAreKept() {
        var project = new BaseProject();
        project.scope(Scope.compile).include(new Dependency("com.example", "used", Version.parse("1.0.0")));
        project.scope(Scope.test).include(new Dependency("com.example", "tested", Version.parse("1.0.0")));
        var resolved = parse(
                        "resolved com.example:used:1.0.0;",
                        "resolved com.example:tested:1.0.0;",
                        "resolved com.example:unused:1.0.0;")
                .resolved();

        assertThat(resolved.filter(BldResolveDepsOperation.usedDependencies(project, true))
                        .map(r -> r.key())
                        .asJava())
                .containsExactlyInAnyOrder("com.example:used", "com.example:tested");
        assertThat(resolved.filter(BldResolveDepsOperation.usedDependencies(project, false))
                        .size())
                .isEqualTo(3);
    }

    @Test
    public void wrapperIsWrittenWithAnUpdatedByHeader() throws Exception {
        var wrapper = directory.resolve("bld-wrapper.properties");
        Files.write(
                wrapper,
                List.of(
                        "#Updated by old 0.0.1",
                        "#Sat Dec 12 10:15:30 NZDT 2026",
                        "bld.extensions=com.example:ext:1.0.0",
                        "bld.version=3.0.1"));

        BldResolveDepsOperation.writeUpdatedBldWrapperProperties(wrapper, parse("resolved com.example:ext:2.0.0;"));

        var lines = Files.readAllLines(wrapper);
        assertThat(lines).hasSize(4);
        assertThat(lines.get(0)).startsWith("#Updated by ").doesNotContain("old 0.0.1");
        assertThat(lines.get(1)).matches("#\\w{3} \\w{3} \\d{2} .* \\d{4}");
        assertThat(lines.subList(2, 4)).containsExactly("bld.extensions=com.example:ext:2.0.0", "bld.version=3.0.1");
    }

    @Test
    public void wrapperIsNotRewrittenWhenNothingChanges() throws Exception {
        var wrapper = directory.resolve("bld-wrapper.properties");
        var original = List.of(
                "#Updated by old 0.0.1", "#Sat Dec 12 10:15:30 NZDT 2026", "bld.extensions=com.example:ext:1.0.0");
        Files.write(wrapper, original);

        BldResolveDepsOperation.writeUpdatedBldWrapperProperties(wrapper, parse("resolved com.example:ext:1.0.0;"));

        assertThat(Files.readAllLines(wrapper)).isEqualTo(original);
    }

    @Test
    public void extensionsWithoutAVersionAreLeftAlone() throws Exception {
        var lines = List.of("bld.extensions.deps=io.repaint:rangeresolver-bld");

        assertThat(BldResolveDepsOperation.updateBldWrapperLines(
                        lines, HashMap.of("io.repaint:rangeresolver-bld", "1.0.1")))
                .isEqualTo(lines);
    }

    @Test
    public void versionlessExtensionsAreWarnedAbout() throws Exception {
        var err = new java.io.ByteArrayOutputStream();
        var original = System.err;
        System.setErr(new java.io.PrintStream(err, true));
        try {
            BldResolveDepsOperation.updateBldWrapperLines(
                    List.of("bld.extensions.deps=io.repaint:rangeresolver-bld,com.example:other:1.0.0"),
                    HashMap.of("io.repaint:rangeresolver-bld", "1.0.1"));
        } finally {
            System.setErr(original);
        }

        assertThat(err.toString())
                .contains("WARNING: bld extension io.repaint:rangeresolver-bld has no version")
                .contains("io.repaint:rangeresolver-bld:1.0.1")
                .doesNotContain("com.example:other");
    }

    @Test
    public void versionlessWarningSuggestsAPlaceholderWithoutAResolution() {
        assertThat(BldResolveDepsOperation.unversionedExtensionWarning("com.example:ext", HashMap.empty()))
                .contains("declare it as com.example:ext:NNN");
    }

    @Test
    public void wrapperWithOnlyVersionlessExtensionsIsNotRewritten() throws Exception {
        var wrapper = directory.resolve("bld-wrapper.properties");
        var original = List.of(
                "bld.extensions.deps = io.repaint\\:rangeresolver-bld, com.uwyn.rife2:bld-generated-version:0.9.9",
                "bld.version=3.0.1");
        Files.write(wrapper, original);

        BldResolveDepsOperation.writeUpdatedBldWrapperProperties(
                wrapper, parse("resolved io.repaint:rangeresolver-bld:1.0.1;"));

        assertThat(Files.readAllLines(wrapper)).isEqualTo(original);
    }

    @Test
    public void missingWrapperIsIgnored() throws Exception {
        var wrapper = directory.resolve("bld-wrapper.properties");

        BldResolveDepsOperation.writeUpdatedBldWrapperProperties(wrapper, parse("resolved com.example:ext:1.0.0;"));

        assertThat(wrapper).doesNotExist();
    }
}
