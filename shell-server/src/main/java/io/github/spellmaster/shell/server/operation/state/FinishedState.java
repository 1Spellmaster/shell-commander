package io.github.spellmaster.shell.server.operation.state;

/** Спільне для кінцевих станів: з них немає переходів, скасовувати вже нічого. */
abstract sealed class FinishedState extends LifecycleState permits CompletedState, FailedState, CancelledState {
}
