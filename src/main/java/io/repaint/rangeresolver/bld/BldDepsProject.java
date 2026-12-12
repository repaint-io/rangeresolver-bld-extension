package io.repaint.rangeresolver.bld;

import rife.bld.BuildCommand;
import rife.bld.Project;

/**
 * A {@link Project} with commands for managing {@code bld.deps}. bld only finds build commands on the
 * build class and its superclasses, so extend this class instead of {@link Project} to get them.
 * <p>
 * Override {@link #configureResolveDeps} or {@link #configureVerifyDeps} to change how the operations
 * run. If {@code resolve-deps} is configured not to lock, {@code lock-deps} accepts its results.
 */
public abstract class BldDepsProject extends Project {

    private final BldResolveDepsOperation resolveDepsOperation = new BldResolveDepsOperation();
    private final BldVerifyDepsOperation verifyDepsOperation = new BldVerifyDepsOperation();
    private final BldLockDepsOperation lockDepsOperation = new BldLockDepsOperation();

    @BuildCommand(value = "resolve-deps", summary = "Resolves bld.deps, locks the results and downloads them")
    public void resolveDeps() throws Exception {
        resolveDepsOperation.executeOnce(() -> configureResolveDeps(resolveDepsOperation.fromProject(this)));
        download();
        purge();
    }

    @BuildCommand(value = "lock-deps", summary = "Locks the resolved versions in bld.deps")
    public void lockDeps() throws Exception {
        lockDepsOperation.executeOnce();
    }

    @BuildCommand(value = "verify-deps", summary = "Verifies all dependencies are declared in bld.deps")
    public void verifyDeps() throws Exception {
        verifyDepsOperation.executeOnce(() -> configureVerifyDeps(verifyDepsOperation.fromProject(this)));
    }

    /**
     * Configures the operation run by {@code resolve-deps}. By default, only the records of dependencies
     * the project uses are kept, and every resolution is locked.
     */
    protected void configureResolveDeps(BldResolveDepsOperation operation) {
        operation.filterUsed(true).lockDeps(true);
    }

    /**
     * Configures the operation run by {@code verify-deps}. By default, undeclared dependencies fail the
     * build.
     */
    protected void configureVerifyDeps(BldVerifyDepsOperation operation) {
        operation.strict(true);
    }
}
