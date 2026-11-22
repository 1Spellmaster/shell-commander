package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;

import java.nio.file.Path;
import java.util.List;

/** Копіювання файлів і каталогів разом із вмістом (ФВ-07). */
public final class CopyOperation extends TransferOperation {

    public CopyOperation(List<Path> sources, Path target, OperationContext context) {
        super(sources, target, context);
    }

    @Override
    protected OperationType type() {
        return OperationType.COPY;
    }

    @Override
    protected String verb() {
        return "копіювати";
    }

    @Override
    protected void process(Path source) {
        copyTree(source, target.resolve(source.getFileName().toString()));
    }

    @Override
    protected String summary(OperationState state) {
        long copied = processedItems() - skippedItems();
        return "Скопійовано " + objects(copied) + " (" + size(doneBytes()) + ")"
                + " у «" + target + "»" + tail(state);
    }
}
