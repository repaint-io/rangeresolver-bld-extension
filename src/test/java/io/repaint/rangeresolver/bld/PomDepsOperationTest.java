package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.bld.PomDeps.repositoryResolver;
import static io.repaint.rangeresolver.bld.PomDepsOperation.EXTENSION_PATTERN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import dev.zazr.control.Option;
import java.time.Duration;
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
}
