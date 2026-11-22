package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Останнє повідомлення операції надходить за будь-якого її результату й вміщується в протокол. */
@Timeout(20)
class OperationRunnerTest {

    private final List<ServerMessage> sent = new CopyOnWriteArrayList<>();
    private final OperationRunner runner = new OperationRunner();
    private final OperationContext context =
            new OperationContext(7, 1, sent::add, null, Clock.systemUTC(), Duration.ZERO);

    @AfterEach
    void close() {
        runner.close();
    }

    @Test
    void errorInOperationStillAnswersClient() throws Exception {
        runner.submit(1, context, () -> {
            throw new StackOverflowError("тестовий збій");
        });
        runner.close();  // чекає на завершення

        ErrorResponse error = assertInstanceOf(ErrorResponse.class, sent.getLast());
        assertEquals(7, error.requestId());
        assertEquals(ErrorCode.INTERNAL_ERROR, error.code());
        assertFalse(runner.cancel(1, 7), "операція не лишилася активною");
    }

    @Test
    void longFailureListComesInPartsWithoutLoss() throws Exception {
        List<Failure> failures = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            failures.add(new Failure("C:\\Тимчасові файли\\Дуже довгий каталог проєкту\\файл номер " + i + ".tmp",
                    "«C:\\Тимчасові файли\\Дуже довгий каталог проєкту\\файл номер " + i + ".tmp» використовується іншою програмою"));
        }
        runner.submit(1, context, () -> new OperationResponse(7, OperationType.DELETE, OperationState.FAILED,
                0, failures, "підсумок"));
        runner.close();

        OperationResponse end = assertInstanceOf(OperationResponse.class, sent.getLast());
        List<Failure> received = new ArrayList<>();
        JsonCodec codec = new JsonCodec();
        for (ServerMessage message : sent) {
            assertTrue(codec.encode(message).length() <= Protocol.MAX_MESSAGE_LENGTH);
            if (message instanceof FailuresResponse part) {
                assertEquals(7, part.requestId());
                received.addAll(part.failures());
            }
        }
        assertTrue(sent.size() > 1, "одного повідомлення замало");
        received.addAll(end.failures());
        assertEquals(failures, received);
        assertEquals("підсумок", end.message());
    }

    @Test
    void shortFailureListStaysInResult() throws Exception {
        OperationResponse result = new OperationResponse(7, OperationType.DELETE, OperationState.FAILED,
                0, List.of(new Failure("C:\\a", "зайнятий")), "підсумок");
        runner.submit(1, context, () -> result);
        runner.close();

        assertEquals(List.of(result), sent);
    }
}
