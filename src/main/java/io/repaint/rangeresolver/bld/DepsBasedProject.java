package io.repaint.rangeresolver.bld;

import rife.bld.Project;

/// A [Project] with the [DepsBuildCommands] for managing `bld.deps`.
public abstract class DepsBasedProject extends Project implements DepsBuildCommands {

    protected DepsBasedProject() {
        registerDepsCommands();
    }
}
