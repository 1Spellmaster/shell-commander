package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Переходи станів операції й поведінка кожного стану. */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class OperationLifecycleTest {

    private final List<ServerMessage> sent = new CopyOnWriteArrayList<>();
    private final CountDownLatch asked = new CountDownLatch(1);
    private final OperationLifecycle lifecycle = new OperationLifecycle(message -> {
        sent.add(message);
        if (message instanceof ConflictResponse || message instanceof FailureResponse) {
            asked.countDown();
        }
    });

    /** Повна таблиця переходів: п'ять станів і п'ять подій; ILLEGAL — подія неможлива. */
    @ParameterizedTest(name = "{0}: {1} -> {2}")
    @CsvSource({
            "CREATED,   START,         RUNNING",
            "CREATED,   COMPLETE,      ILLEGAL",
            "CREATED,   COMPLETE_FAIL, ILLEGAL",
            "CREATED,   FAIL,          FAILED",
            "CREATED,   CANCEL,        CANCELLED",
            "RUNNING,   START,         ILLEGAL",
            "RUNNING,   COMPLETE,      COMPLETED",
            "RUNNING,   COMPLETE_FAIL, FAILED",
            "RUNNING,   FAIL,          FAILED",
            "RUNNING,   CANCEL,        CANCELLED",
            "COMPLETED, START,         ILLEGAL",
            "COMPLETED, COMPLETE,      ILLEGAL",
            "COMPLETED, COMPLETE_FAIL, ILLEGAL",
            "COMPLETED, FAIL,          ILLEGAL",
            "COMPLETED, CANCEL,        COMPLETED",
            "FAILED,    START,         ILLEGAL",
            "FAILED,    COMPLETE,      ILLEGAL",
            "FAILED,    COMPLETE_FAIL, ILLEGAL",
            "FAILED,    FAIL,          ILLEGAL",
            "FAILED,    CANCEL,        FAILED",
            "CANCELLED, START,         CANCELLED",
            "CANCELLED, COMPLETE,      CANCELLED",
            "CANCELLED, COMPLETE_FAIL, CANCELLED",
            "CANCELLED, FAIL,          CANCELLED",
            "CANCELLED, CANCEL,        CANCELLED"})
    void transitions(OperationState from, String event, String expected) {
        bringTo(from);
        assertEquals(from, lifecycle.state());
        if (expected.equals("ILLEGAL")) {
            assertThrows(IllegalStateException.class, () -> fire(event));
            assertEquals(from, lifecycle.state(), "після неможливої події стан не змінюється");
        } else {
            fire(event);
            assertEquals(OperationState.valueOf(expected), lifecycle.state());
        }
    }

    private void bringTo(OperationState state) {
        if (state == OperationState.CREATED) {
            return;
        }
        lifecycle.start();
        switch (state) {
            case COMPLETED -> lifecycle.complete(false);
            case FAILED -> lifecycle.fail();
            case CANCELLED -> lifecycle.cancel();
            default -> { }
        }
    }

    private void fire(String event) {
        switch (event) {
            case "START" -> lifecycle.start();
            case "COMPLETE" -> lifecycle.complete(false);
            case "COMPLETE_FAIL" -> lifecycle.complete(true);
            case "FAIL" -> lifecycle.fail();
            case "CANCEL" -> lifecycle.cancel();
            default -> throw new IllegalArgumentException(event);
        }
    }

    @ParameterizedTest
    @CsvSource({"CREATED, false, true", "RUNNING, true, true", "COMPLETED, false, false",
            "FAILED, false, false", "CANCELLED, false, false"})
    void behaviourDependsOnState(OperationState state, boolean works, boolean cancellable) {
        bringTo(state);
        assertEquals(works, lifecycle.canContinue());
        lifecycle.report(new ProgressResponse(1, null, 0, 1, 0, 0));
        assertEquals(works ? 1 : 0, sent.size(), "хід виконання — лише під час виконання");
        assertFalse(lifecycle.decide(ConflictAction.SKIP, false), "ніхто не питав");
        assertFalse(lifecycle.proceed(false), "операція не зупинялася");
        if (!works) {
            assertNull(lifecycle.resolveConflict(question()));
            lifecycle.confirmContinue(failure());
            assertTrue(sent.isEmpty(), "запитує лише операція, що виконується");
        }
        assertEquals(cancellable, lifecycle.cancel());
    }

    @Test
    void waitsForDecisionOfUser() throws Exception {
        lifecycle.start();
        CompletableFuture<ConflictAction> answer = askInBackground();
        assertFalse(answer.isDone());
        assertEquals(OperationState.RUNNING, lifecycle.state(), "очікування — частина виконання");
        assertTrue(lifecycle.decide(ConflictAction.RENAME, false));
        assertEquals(ConflictAction.RENAME, answer.get(5, TimeUnit.SECONDS));
        assertFalse(lifecycle.decide(ConflictAction.REPLACE, false), "друга відповідь зайва");
    }

    @Test
    void cancellingReleasesWaitingOperation() throws Exception {
        lifecycle.start();
        CompletableFuture<ConflictAction> answer = askInBackground();
        assertTrue(lifecycle.cancel());
        assertNull(answer.get(5, TimeUnit.SECONDS));
        assertEquals(OperationState.CANCELLED, lifecycle.state());
        assertFalse(lifecycle.decide(ConflictAction.REPLACE, true));
    }

    @Test
    void decisionForAllIsNotAskedAgain() throws Exception {
        lifecycle.start();
        CompletableFuture<ConflictAction> first = askInBackground();
        assertTrue(lifecycle.decide(ConflictAction.SKIP, true));
        assertEquals(ConflictAction.SKIP, first.get(5, TimeUnit.SECONDS));
        assertEquals(ConflictAction.SKIP, lifecycle.resolveConflict(question()));
        assertEquals(1, sent.size());
    }

    @Test
    void answerMayArriveBeforeSendingReturns() {
        OperationLifecycle[] self = new OperationLifecycle[1];
        Consumer<ServerMessage> quickClient = message -> self[0].decide(ConflictAction.REPLACE, false);
        self[0] = new OperationLifecycle(quickClient);
        self[0].start();
        assertEquals(ConflictAction.REPLACE, self[0].resolveConflict(question()));
    }

    @Test
    void cancelMayArriveBeforeSendingReturns() {
        OperationLifecycle[] self = new OperationLifecycle[1];
        self[0] = new OperationLifecycle(message -> self[0].cancel());
        self[0].start();
        assertNull(self[0].resolveConflict(question()));
    }

    @Test
    void pauseAfterFailureLastsUntilContinue() throws Exception {
        lifecycle.start();
        CompletableFuture<Void> paused = pauseInBackground();
        assertFalse(paused.isDone());
        assertEquals(OperationState.RUNNING, lifecycle.state(), "пауза — частина виконання");
        assertFalse(lifecycle.decide(ConflictAction.REPLACE, true), "рішення про конфлікт паузу не знімає");
        assertFalse(paused.isDone());
        assertTrue(lifecycle.proceed(false));
        paused.get(5, TimeUnit.SECONDS);
        assertTrue(lifecycle.canContinue());
        assertFalse(lifecycle.proceed(false), "друга відповідь зайва");
    }

    @Test
    void cancellingReleasesPause() throws Exception {
        lifecycle.start();
        CompletableFuture<Void> paused = pauseInBackground();
        assertTrue(lifecycle.cancel());
        paused.get(5, TimeUnit.SECONDS);
        assertFalse(lifecycle.canContinue());
        assertFalse(lifecycle.proceed(true));
    }

    @Test
    void continueForAllDoesNotPauseAgainButStillAsksAboutConflicts() throws Exception {
        lifecycle.start();
        CompletableFuture<Void> paused = pauseInBackground();
        assertTrue(lifecycle.proceed(true));
        paused.get(5, TimeUnit.SECONDS);
        lifecycle.confirmContinue(failure());
        assertEquals(1, sent.size());

        CompletableFuture<ConflictAction> answer = new CompletableFuture<>();
        Thread thread = new Thread(() -> answer.complete(lifecycle.resolveConflict(question())));
        thread.setDaemon(true);
        thread.start();
        while (sent.size() < 2) {
            Thread.sleep(5);
        }
        assertFalse(lifecycle.proceed(true), "«Продовжити» не відповідає на конфлікт");
        assertTrue(lifecycle.decide(ConflictAction.SKIP, false));
        assertEquals(ConflictAction.SKIP, answer.get(5, TimeUnit.SECONDS));
    }

    @Test
    void continueMayArriveBeforeSendingReturns() {
        OperationLifecycle[] self = new OperationLifecycle[1];
        self[0] = new OperationLifecycle(message -> self[0].proceed(false));
        self[0].start();
        self[0].confirmContinue(failure());
        assertTrue(self[0].canContinue());
    }

    private CompletableFuture<Void> pauseInBackground() throws InterruptedException {
        CompletableFuture<Void> paused = new CompletableFuture<>();
        Thread thread = new Thread(() -> {
            lifecycle.confirmContinue(failure());
            paused.complete(null);
        });
        thread.setDaemon(true);
        thread.start();
        assertTrue(asked.await(5, TimeUnit.SECONDS));
        return paused;
    }

    private static FailureResponse failure() {
        return new FailureResponse(1, new Failure("C:\\a.txt", "Немає доступу"));
    }

    @Test
    void cancelAndCompletionRaceHasOneWinner() {
        for (int i = 0; i < 2_000; i++) {
            OperationLifecycle l = new OperationLifecycle(message -> { });
            l.start();
            CompletableFuture<Boolean> cancelled = CompletableFuture.supplyAsync(l::cancel);
            l.complete(false);
            assertEquals(cancelled.join() ? OperationState.CANCELLED : OperationState.COMPLETED, l.state());
        }
    }

    private CompletableFuture<ConflictAction> askInBackground() throws InterruptedException {
        CompletableFuture<ConflictAction> answer = new CompletableFuture<>();
        Thread thread = new Thread(() -> answer.complete(lifecycle.resolveConflict(question())));
        thread.setDaemon(true);
        thread.start();
        assertTrue(asked.await(5, TimeUnit.SECONDS));
        return answer;
    }

    private static ConflictResponse question() {
        FileInfo file = new FileInfo("a.txt", "C:\\a.txt", false, 1, Instant.EPOCH, false);
        return new ConflictResponse(1, file, file);
    }
}
