package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.TestScripts.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rife.bld.dependencies.Dependency;
import rife.ioc.HierarchicalProperties;

public class BldDepsTest {

    @TempDir
    Path directory;

    @Test
    public void rife2ReleasesIsADefaultRepository() {
        assertThat(BldDeps.repositoryResolver())
                .extracting("defaultRepositories")
                .isEqualTo(dev.zazr.collection.List.of("https://repo.rife2.com/releases/"));
    }

    @Test
    public void snapshotsWithAQualifierBeforeSnapshotAreFetchedByTheirLiteralName() {
        assertThat(BldDeps.version("1.3.1-5-SNAPSHOT"))
                .isInstanceOf(rife.bld.dependencies.VersionGeneric.class)
                .hasToString("1.3.1-5-SNAPSHOT");
        assertThat(BldDeps.version("1.3.1-SNAPSHOT")).isInstanceOf(rife.bld.dependencies.VersionNumber.class);
        assertThat(BldDeps.version("1.3.1")).isInstanceOf(rife.bld.dependencies.VersionNumber.class);
    }

    @Test
    public void versionsAreLoadedAsProperties() {
        var properties = new HierarchicalProperties();

        load(
                properties,
                "alias com.example:load-b as load.b.number;",
                "resolved com.example:load-a:1.0.0;",
                "locked com.example:load-b:2.0.0;",
                "deprecated com.example:load-c:3.0.0;",
                "blacklisted com.example:load-d:4.0.0;");

        assertThat(properties.getValueString("load-a.version")).isEqualTo("1.0.0");
        assertThat(properties.getValueString("load.b.number")).isEqualTo("2.0.0");
        assertThat(properties.getValueString("load-c.version")).isEqualTo("3.0.0");
        assertThat(properties.contains("load-d.version")).isFalse();
        assertThat(System.getProperty("load-a.version")).isEqualTo("1.0.0");
    }

    @Test
    public void loadingAgainUpdatesTheProperties() {
        var properties = new HierarchicalProperties();

        load(properties, "resolved com.example:load-again:1.0.0;");
        load(properties, "resolved com.example:load-again:1.1.0;");

        assertThat(properties.getValueString("load-again.version")).isEqualTo("1.1.0");
        assertThat(System.getProperty("load-again.version")).isEqualTo("1.1.0");
    }

    @Test
    public void propertiesTheUserSetAreKept() {
        var properties = new HierarchicalProperties();
        properties.put("load-user.version", "9.9.9");

        load(properties, "resolved com.example:load-user:1.0.0;");

        assertThat(properties.getValueString("load-user.version")).isEqualTo("9.9.9");
        assertThat(System.getProperty("load-user.version")).isNull();
    }

    @Test
    public void theFirstOfTwoArtifactsWithTheSamePropertyIsUsed() {
        var properties = new HierarchicalProperties();

        load(properties, "resolved com.b:load-same:2.0.0;", "resolved com.a:load-same:1.0.0;");

        assertThat(properties.getValueString("load-same.version")).isEqualTo("1.0.0");
    }

    private static void load(HierarchicalProperties properties, String... statements) {
        BldDeps.loadProperties(BldDeps.Resolutions.of(parse(statements)), properties);
    }

    @Test
    public void bldDepsIsPreferredOverPomDeps() throws Exception {
        Files.writeString(directory.resolve("bld.deps"), "");
        Files.writeString(directory.resolve("pom.deps"), "");

        assertThat(BldDeps.depsFile(directory.toFile()))
                .isEqualTo(directory.resolve("bld.deps").toFile());
    }

    @Test
    public void pomDepsIsUsedWhenThereIsNoBldDeps() throws Exception {
        Files.writeString(directory.resolve("pom.deps"), "");

        assertThat(BldDeps.depsFile(directory.toFile()))
                .isEqualTo(directory.resolve("pom.deps").toFile());
    }

    @Test
    public void bldDepsIsUsedWhenNeitherExists() {
        assertThat(BldDeps.depsFile(directory.toFile()))
                .isEqualTo(directory.resolve("bld.deps").toFile());
    }

    @Test
    public void depsFileIsAbsolute() {
        assertThat(BldDeps.depsFile(new File("")).isAbsolute()).isTrue();
    }

    @Test
    public void resolvedDeprecatedAndLockedArtifactsAreUsable() {
        var resolutions = BldDeps.usableResolutions(parse(
                "resolved com.example:resolved:1.0.0;",
                "deprecated com.example:deprecated:2.0.0;",
                "locked com.example:locked:3.0.0;"));

        assertThat(resolutions.keySet().stream().toList())
                .containsExactlyInAnyOrder("com.example:resolved", "com.example:deprecated", "com.example:locked");
        assertThat(resolutions.get("com.example:locked").get().version()).isEqualTo("3.0.0");
    }

    @Test
    public void blacklistedArtifactsAreNotUsable() {
        var resolutions = BldDeps.usableResolutions(parse("blacklisted com.example:bad:1.0.0;"));

        assertThat(resolutions.isEmpty()).isTrue();
    }

    @Test
    public void resolvedVersionIsUsedOverTheFallback() {
        var resolutions = BldDeps.Resolutions.of(parse("resolved com.example:a:2.0.0;"));

        assertThat(BldDeps.dep(resolutions, "com.example:a", "1.0.0").version()).hasToString("2.0.0");
    }

    @Test
    public void fallbackIsUsedForUnresolvedArtifacts() {
        Dependency dependency = BldDeps.dep(BldDeps.Resolutions.NONE, "com.example:a", "1.0.0");

        assertThat(dependency.groupId()).isEqualTo("com.example");
        assertThat(dependency.artifactId()).isEqualTo("a");
        assertThat(dependency.version()).hasToString("1.0.0");
    }

    @Test
    public void unresolvedArtifactsWithoutAFallbackFail() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> BldDeps.dep(BldDeps.Resolutions.NONE, "com.example:a", null))
                .withMessageContaining("com.example:a");
    }

    @Test
    public void blacklistedArtifactsFailEvenWithAFallback() {
        var resolutions = BldDeps.Resolutions.of(parse("blacklisted com.example:bad:1.0.0;"));

        assertThatIllegalArgumentException()
                .isThrownBy(() -> BldDeps.dep(resolutions, "com.example:bad", "1.0.0"))
                .withMessageContaining("blacklisted");
    }

    @Test
    public void fallbackNeedsAGroupAndArtifact() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> BldDeps.dep(BldDeps.Resolutions.NONE, "just-an-artifact", "1.0.0"))
                .withMessageContaining("group:artifact");
    }
}
