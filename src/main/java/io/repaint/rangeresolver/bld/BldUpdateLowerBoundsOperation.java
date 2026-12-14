package io.repaint.rangeresolver.bld;

import static io.repaint.rangeresolver.api.ResolveType.BLACKLIST;
import static java.util.function.UnaryOperator.identity;

import dev.zazr.collection.List;
import dev.zazr.collection.Map;
import io.repaint.rangeresolver.api.RangeResolver;
import io.repaint.rangeresolver.api.Resolve;
import io.repaint.rangeresolver.api.Resolved;
import java.io.File;
import java.io.IOException;
import rife.bld.operations.AbstractOperation;

/// Raises the lower bound of each `resolve`, `override` and `deprecate` statement in the deps file to
/// the version its `resolved`, `locked` or `deprecated` record holds. Nothing is resolved, so no
/// repository is contacted and the records are left as they are. `blacklist` statements are left
/// alone, as raising their lower bound would stop older versions being blacklisted.
public class BldUpdateLowerBoundsOperation extends AbstractOperation<BldUpdateLowerBoundsOperation> {

    private File patchDirectory;
    private String patchAuthor;

    /// Writes the changes made to the deps file as git patches, one for each artifact, to
    /// `patchDirectory`; `null`, the default, writes none.
    public BldUpdateLowerBoundsOperation patchDirectory(File patchDirectory) {
        this.patchDirectory = patchDirectory;
        return this;
    }

    /// The author of the patches written to [#patchDirectory], as `Name <email>`; `null`, the
    /// default, uses `Range Resolver <rangeresolver@repaint.io>`.
    public BldUpdateLowerBoundsOperation patchAuthor(String patchAuthor) {
        this.patchAuthor = patchAuthor;
        return this;
    }

    @Override
    public void execute() throws Exception {
        update(BldDeps.getDepsFile(), patchDirectory, patchAuthor);
    }

    static void update(File deps) throws IOException {
        update(deps, null, null);
    }

    static void update(File deps, File patchDirectory, String patchAuthor) throws IOException {
        if (!deps.exists()) {
            throw new IllegalStateException("No deps file to update: " + deps.getPath());
        }

        BldDeps.writeRangeResolveSource(
                updateLowerBounds(BldDeps.rangeResolver(deps)), deps, patchDirectory, patchAuthor);
        BldDeps.reload();
        System.out.println("Updated lower bounds in " + deps.getName() + ".");
    }

    /// Raises the lower bound of each statement with a record to the recorded version. A `resolved`
    /// record takes precedence over a `locked` one, as it is the newer.
    static RangeResolver updateLowerBounds(RangeResolver rangeResolver) {
        Map<String, Resolved> recorded = List.<Resolved>empty()
                .appendAll(rangeResolver.locked())
                .appendAll(rangeResolver.deprecated())
                .appendAll(rangeResolver.resolved())
                .toMap(Resolved::key, identity());

        return rangeResolver.withResolves(rangeResolver
                .resolves()
                .map(resolve -> resolve.resolveType() == BLACKLIST
                        ? resolve
                        : recorded.get(resolve.key())
                                .map(record -> updateLowerBound(resolve, record.version()))
                                .getOrElse(resolve)));
    }

    private static Resolve updateLowerBound(Resolve resolve, String version) {
        try {
            return resolve.withRange(resolve.range().withLower(version));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Unable to resolve: %s - %s".formatted(resolve.key(), e.getMessage()), e);
        }
    }
}
