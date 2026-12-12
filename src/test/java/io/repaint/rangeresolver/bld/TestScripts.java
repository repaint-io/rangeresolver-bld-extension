package io.repaint.rangeresolver.bld;

import io.repaint.rangeresolver.api.RangeResolver;
import io.repaint.rangeresolver.lang.RangeResolverProcessor;
import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;

final class TestScripts {

    private TestScripts() {}

    static RangeResolver parse(String... statements) {
        try {
            return RangeResolverProcessor.parseRangeResolver(
                    "test.deps", new StringReader(String.join("\n", statements)), "", "");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
