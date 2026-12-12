package io.repaint.rangeresolver.bld;

import java.io.File;
import java.io.IOException;
import rife.bld.operations.AbstractOperation;

/**
 * Moves every {@code resolved} record in the deps file to {@code locked}, accepting the versions the
 * last resolution chose. Nothing is resolved, so no versions change.
 */
public class BldLockDepsOperation extends AbstractOperation<BldLockDepsOperation> {

    @Override
    public void execute() throws Exception {
        lock(BldDeps.getDepsFile());
    }

    static void lock(File deps) throws IOException {
        if (!deps.exists()) {
            throw new IllegalStateException("No deps file to lock: " + deps.getPath());
        }

        var resolver = BldDeps.rangeResolver(deps);
        if (resolver.resolved().isEmpty()) {
            System.out.println("Nothing to lock in " + deps.getName() + ".");
            return;
        }

        BldDeps.writeRangeResolveSource(BldResolveDepsOperation.lock(resolver), deps);
        BldDeps.reload();
        System.out.printf("Locked %d dependencies in %s.%n", resolver.resolved().size(), deps.getName());
    }
}
