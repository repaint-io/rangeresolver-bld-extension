package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.TestScripts.parse;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class BldDepsTest {

    @TempDir
    Path directory;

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
}
