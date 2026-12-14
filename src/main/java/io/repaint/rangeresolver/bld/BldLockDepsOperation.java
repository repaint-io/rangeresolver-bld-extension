package io.repaint.rangeresolver.bld;

import java.io.File;
import java.io.IOException;
import rife.bld.operations.AbstractOperation;

/// Moves every `resolved` record in the deps file to `locked`, accepting the versions the
/// last resolution chose. Nothing is resolved, so no versions change.
public class BldLockDepsOperation extends AbstractOperation<BldLockDepsOperation> {

    private File patchDirectory;
    private String patchAuthor;

    /// Writes the changes made to the deps file as git patches, one for each artifact, to
    /// `patchDirectory`; `null`, the default, writes none.
    public BldLockDepsOperation patchDirectory(File patchDirectory) {
        this.patchDirectory = patchDirectory;
        return this;
    }

    /// The author of the patches written to [#patchDirectory], as `Name <email>`; `null`, the
    /// default, uses `Range Resolver <rangeresolver@repaint.io>`.
    public BldLockDepsOperation patchAuthor(String patchAuthor) {
        this.patchAuthor = patchAuthor;
        return this;
    }

    @Override
    public void execute() throws Exception {
        lock(BldDeps.getDepsFile(), patchDirectory, patchAuthor);
    }

    static void lock(File deps) throws IOException {
        lock(deps, null, null);
    }

    static void lock(File deps, File patchDirectory, String patchAuthor) throws IOException {
        if (!deps.exists()) {
            throw new IllegalStateException("No deps file to lock: " + deps.getPath());
        }

        var resolver = BldDeps.rangeResolver(deps);
        if (resolver.resolved().isEmpty()) {
            System.out.println("Nothing to lock in " + deps.getName() + ".");
            return;
        }

        BldDeps.writeRangeResolveSource(BldResolveDepsOperation.lock(resolver), deps, patchDirectory, patchAuthor);
        BldDeps.reload();
        System.out.printf("Locked %d dependencies in %s.%n", resolver.resolved().size(), deps.getName());
    }
}
