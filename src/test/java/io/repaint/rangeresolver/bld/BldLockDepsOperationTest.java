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
