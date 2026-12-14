package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.TestScripts.parse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import io.repaint.rangeresolver.api.RangeResolver;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class BldUpdateLowerBoundsOperationTest {

    @TempDir
    Path directory;

    @Test
    public void raisesLowerBoundsToRecordedVersions() {
        var updated = BldUpdateLowerBoundsOperation.updateLowerBounds(parse(
                "resolve highest com.example:resolved:[1.0.0,2.0.0);",
                "resolve highest com.example:locked:[1.0.0,2.0.0);",
                "deprecate highest com.example:deprecated:[1.0.0,2.0.0);",
                "resolve highest com.example:unrecorded:[1.0.0,2.0.0);",
                "resolved com.example:resolved:1.2.0;",
                "locked com.example:locked:1.3.0;",
                "deprecated com.example:deprecated:1.4.0;"));

        assertThat(ranges(updated))
                .containsExactlyInAnyOrder(
                        "com.example:resolved:[1.2.0,2.0.0)",
                        "com.example:locked:[1.3.0,2.0.0)",
                        "com.example:deprecated:[1.4.0,2.0.0)",
                        "com.example:unrecorded:[1.0.0,2.0.0)");
    }

    @Test
    public void blacklistIsLeftAlone() {
        var updated = BldUpdateLowerBoundsOperation.updateLowerBounds(parse(
                "resolve highest com.example:a:[1.0.0,2.0.0);",
                "blacklist highest com.example:a:[1.0.0,1.1.0);",
                "locked com.example:a:1.2.0;"));

        assertThat(updated.resolves().map(r -> r.range().asVersionRange()).asJava())
                .containsExactlyInAnyOrder("[1.2.0,2.0.0)", "[1.0.0,1.1.0)");
    }

    @Test
    public void resolvedRecordTakesPrecedenceOverLocked() {
        var updated = BldUpdateLowerBoundsOperation.updateLowerBounds(parse(
                "resolve highest com.example:a:[1.0.0,2.0.0);",
                "locked com.example:a:1.2.0;",
                "resolved com.example:a:1.5.0;"));

        assertThat(ranges(updated)).containsExactly("com.example:a:[1.5.0,2.0.0)");
    }

    @Test
    public void aRecordOutsideTheRangeNamesTheArtifact() {
        var rangeResolver = parse("resolve highest com.example:a:[1.0.0,1.1.0);", "locked com.example:a:1.2.0;");

        assertThatIllegalArgumentException()
                .isThrownBy(() -> BldUpdateLowerBoundsOperation.updateLowerBounds(rangeResolver))
                .withMessageStartingWith("Unable to resolve: com.example:a");
    }

    @Test
    public void depsFileIsRewrittenKeepingItsRecords() throws Exception {
        var deps = directory.resolve("bld.deps");
        Files.writeString(deps, """
            resolve highest com.example:a:[1.0.0,2.0.0);
            locked com.example:a:1.2.0;
            """);

        BldUpdateLowerBoundsOperation.update(deps.toFile());

        var updated = BldDeps.rangeResolver(deps.toFile());
        assertThat(ranges(updated)).containsExactly("com.example:a:[1.2.0,2.0.0)");
        assertThat(updated.locked().map(r -> r.key() + ":" + r.version()).asJava())
                .containsExactly("com.example:a:1.2.0");
    }

    @Test
    public void missingDepsFileFails() {
        assertThatIllegalStateException()
                .isThrownBy(() -> BldUpdateLowerBoundsOperation.update(
                        directory.resolve("bld.deps").toFile()));
    }

    private static java.util.List<String> ranges(RangeResolver rangeResolver) {
        return rangeResolver
                .resolves()
                .map(r -> r.key() + ":" + r.range().asVersionRange())
                .asJava();
    }
}
