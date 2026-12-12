package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.PomDeps.repositoryResolver;
import static io.repaint.rangeresolver.bld.PomDepsOperation.EXTENSION_PATTERN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import dev.zazr.collection.HashMap;
import dev.zazr.control.Option;
import java.time.Duration;
import java.util.List;
import org.assertj.core.api.Fail;
import org.junit.jupiter.api.Test;

public class PomDepsOperationTest {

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
        var resolver = new PomDepsOperation().cooldown(7).applyCooldown(repositoryResolver());

        assertThat(resolver).extracting("cooldownOverride").isEqualTo(Option.some(Duration.ofDays(7)));
    }

    @Test
    public void zeroCooldownDisablesCooldown() {
        var resolver = new PomDepsOperation().cooldown(0).applyCooldown(repositoryResolver());

        assertThat(resolver).extracting("cooldownOverride").isEqualTo(Option.some(Duration.ZERO));
    }

    @Test
    public void noCooldownLeavesRepositoryResolverUnchanged() {
        var original = repositoryResolver();

        assertThat(new PomDepsOperation().applyCooldown(original)).isSameAs(original);
    }

    @Test
    public void negativeCooldownIsRejected() {
        var operation = new PomDepsOperation().cooldown(-1);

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

        var updated =
                PomDepsOperation.updateBldWrapperLines(lines, HashMap.of("io.repaint:rangeresolver-bld", "1.0.1"));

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

        assertThat(PomDepsOperation.stripUpdatedByHeader(lines)).containsExactly("# keep me", "bld.version=3.0.1");
    }

    @Test
    public void filesWithoutHeaderAreUnchanged() {
        var lines = List.of("# keep me", "bld.version=3.0.1");

        assertThat(PomDepsOperation.stripUpdatedByHeader(lines)).isEqualTo(lines);
    }
}
