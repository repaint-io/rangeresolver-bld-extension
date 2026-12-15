package io.repaint.rangeresolver.bld;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class BldLockDepsOperationTest {

    @TempDir
    Path directory;

    @Test
    public void resolvedRecordsAreLocked() throws Exception {
        var deps = directory.resolve("bld.deps");
        Files.writeString(deps, """
            resolve highest com.example:a:[1.0.0,2.0.0);
            resolved com.example:a:1.2.0;
            locked com.example:b:3.0.0;
            """);

        BldLockDepsOperation.lock(deps.toFile());

        var locked = BldDeps.rangeResolver(deps.toFile());
        assertThat(locked.resolved().isEmpty()).isTrue();
        assertThat(locked.locked().map(r -> r.key() + ":" + r.version()).asJava())
                .containsExactlyInAnyOrder("com.example:a:1.2.0", "com.example:b:3.0.0");
        assertThat(Files.readString(deps)).contains("resolve highest com.example:a:[1.0.0,2.0.0)");
    }

    @Test
    public void lockedRecordsAreWrittenAsPatches() throws Exception {
        var deps = directory.resolve("bld.deps");
        Files.writeString(deps, """

            resolve highest com.example:a:[1.0.0,2.0.0);
            resolve highest com.example:b:[1.0.0,2.0.0);

            resolved com.example:a:1.2.0;
            resolved com.example:b:1.3.0;
            """);
        var patches = directory.resolve("build/deps-patches");

        BldLockDepsOperation.lock(deps.toFile(), patches.toFile(), "Example <deps@example.com>");

        try (var files = Files.list(patches)) {
            assertThat(files.map(p -> p.getFileName().toString()).sorted())
                    .containsExactly(
                            "0001-build-deps-Locked-com-example-a-at-1-2-0.patch",
                            "0002-build-deps-Locked-com-example-b-at-1-3-0.patch");
        }
        assertThat(Files.readString(patches.resolve("0001-build-deps-Locked-com-example-a-at-1-2-0.patch")))
                .contains("From: Example <deps@example.com>")
                .contains("Subject: [PATCH 1/2] build(deps): Locked com.example:a at 1.2.0")
                .contains("diff --git a/bld.deps b/bld.deps");
    }

    @Test
    public void patchesCoverEveryCommandInTheRun() throws Exception {
        var deps = directory.resolve("bld.deps");
        Files.writeString(deps, """

            resolve highest com.example:a:[1.0.0,2.0.0);

            resolved com.example:a:1.2.0;
            """);
        var patches = directory.resolve("build/deps-patches");

        // As `./bld lock-deps update-lower-bounds` would; the second replaces the first's patches.
        BldLockDepsOperation.lock(deps.toFile(), patches.toFile(), null);
        BldUpdateLowerBoundsOperation.update(deps.toFile(), patches.toFile(), null);

        try (var files = Files.list(patches)) {
            assertThat(files.map(p -> p.getFileName().toString()))
                    .containsExactly("0001-build-deps-Locked-com-example-a-at-1-2-0.patch");
        }
        assertThat(Files.readString(patches.resolve("0001-build-deps-Locked-com-example-a-at-1-2-0.patch")))
                .contains("-resolve highest com.example:a:[1.0.0,2.0.0);")
                .contains("+resolve highest com.example:a:[1.2.0,2.0.0);")
                .contains("-resolved com.example:a:1.2.0;")
                .contains("+locked com.example:a:1.2.0;");
    }

    @Test
    public void depsFileIsUntouchedWhenNothingIsResolved() throws Exception {
        var deps = directory.resolve("bld.deps");
        var original = "locked com.example:b:3.0.0;\n";
        Files.writeString(deps, original);

        BldLockDepsOperation.lock(deps.toFile());

        assertThat(Files.readString(deps)).isEqualTo(original);
    }

    @Test
    public void missingDepsFileFails() {
        assertThatIllegalStateException()
                .isThrownBy(() ->
                        BldLockDepsOperation.lock(directory.resolve("bld.deps").toFile()));
    }
}
