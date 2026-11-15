package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;

/**
 * Переміщення файлів і каталогів (ФВ-08). У межах одного диска об'єкт просто перейменовується
 * (миттєво, незалежно від розміру); між дисками — копіюється, а потім видаляється з джерела.
 */
public final class MoveOperation extends TransferOperation {

    public MoveOperation(List<Path> sources, Path target, OperationContext context) {
        super(sources, target, context);
    }

    @Override
    protected OperationType type() {
        return OperationType.MOVE;
    }

    @Override
    protected String verb() {
        return "перемістити";
    }

    @Override
    protected void process(Path source) {
        Path dest = target.resolve(source.getFileName().toString());
        boolean replace = false;
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            boolean bothDirs = Files.isDirectory(source) && Files.isDirectory(dest);
            if (bothDirs) {
                moveByCopy(source, dest);  // однойменні каталоги об'єднуються
                return;
            }
            ConflictAction action = resolveConflict(source, dest);
            if (action == null) {
                context.cancel();
                return;
            }
            switch (action) {
                case SKIP -> {
                    long[] m = measure(source);
                    skipped(source, m[0], m[1]);
                    return;
                }
                case RENAME -> dest = uniqueName(dest);
                case REPLACE -> {
                    if (Files.isDirectory(dest) || Files.isDirectory(source)) {
                        fail(source, "Файл і каталог з однаковим іменем не можна замінити один одним");
                        return;
                    }
                    replace = true;
                }
            }
        }
        if (sameStore(source, target)) {
            long[] m = measure(source);
            try {
                Files.move(source, dest, replaceOptions(replace));
                for (long i = 0; i < m[0]; i++) {
                    processed(source, i == 0 ? m[1] : 0);
                }
            } catch (IOException e) {
                fail(source, e);
            }
        } else {
            moveByCopy(source, dest);
        }
    }

    /** Переміщення між дисками: копіювання, а потім видалення джерела, якщо все скопійовано. */
    private void moveByCopy(Path source, Path dest) {
        boolean hadFailures = hasFailures();
        long skippedBefore = skippedItems();
        copyTree(source, dest);
        if (!cancelled() && hadFailures == hasFailures() && skippedBefore == skippedItems()) {
            deleteTree(source, false);
        }
    }

    @Override
    protected String summary(OperationState state) {
        return "Переміщено " + objects(processedItems() - skippedItems()) + " (" + size(doneBytes()) + ")"
                + " у «" + target + "»" + tail(state);
    }
}
