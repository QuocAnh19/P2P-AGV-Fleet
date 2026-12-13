package com.agv.fleet.ui;

/**
 * Holds at most one prepared scenario start action so scenarios wait in READY
 * state until explicitly triggered once by the user.
 */
final class PendingScenarioStarter {

    private Runnable pendingAction;

    synchronized void prepare(Runnable action) {
        this.pendingAction = action;
    }

    synchronized boolean start() {
        Runnable action = this.pendingAction;
        if (action == null) {
            return false;
        }
        this.pendingAction = null;
        action.run();
        return true;
    }

    synchronized void cancel() {
        this.pendingAction = null;
    }

    synchronized boolean hasPending() {
        return this.pendingAction != null;
    }
}
