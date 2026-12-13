package io.repaint.rangeresolver.bld;

import rife.bld.WebProject;

/// A [WebProject] with the [DepsBuildCommands] for managing `bld.deps`.
public abstract class DepsBasedWebProject extends WebProject implements DepsBuildCommands {

    protected DepsBasedWebProject() {
        registerDepsCommands();
    }
}
