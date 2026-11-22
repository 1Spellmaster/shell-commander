package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

/**
 * Творець файлових операцій — шаблон Factory Method.
 *
 * <p>Метод {@link #run} однаковий для всіх операцій: створює операцію фабричним методом
 * {@link #createOperation} і виконує її шаблонним методом {@link FileOperation#execute()}.
 * Кожен нащадок створює операцію свого типу; код, що запускає операції за командами
 * оболонки, обирає творця за типом операції й не залежить від конкретних класів операцій.
 */
public abstract class OperationCreator {

    /** Створює й виконує операцію. */
    public final OperationResponse run(OperationRequest request, OperationContext context) {
        FileOperation operation = createOperation(request, context);
        return operation.execute();
    }

    /** Фабричний метод: створює операцію конкретного типу. */
    protected abstract FileOperation createOperation(OperationRequest request, OperationContext context);

    /** Творці для всіх типів файлових операцій. */
    public static Map<OperationType, OperationCreator> standard() {
        Map<OperationType, OperationCreator> creators = new EnumMap<>(OperationType.class);
        creators.put(OperationType.COPY, new CopyCreator());
        creators.put(OperationType.MOVE, new MoveCreator());
        creators.put(OperationType.RENAME, new RenameCreator());
        creators.put(OperationType.DELETE, new DeleteCreator());
        creators.put(OperationType.MKDIR, new MkdirCreator());
        creators.put(OperationType.FIND, new SearchCreator());
        return Map.copyOf(creators);
    }

    /** Творець копіювання. */
    public static final class CopyCreator extends OperationCreator {
        @Override
        protected FileOperation createOperation(OperationRequest r, OperationContext context) {
            return new CopyOperation(r.sources(), r.target(), context);
        }
    }

    /** Творець переміщення. */
    public static final class MoveCreator extends OperationCreator {
        @Override
        protected FileOperation createOperation(OperationRequest r, OperationContext context) {
            return new MoveOperation(r.sources(), r.target(), context);
        }
    }

    /** Творець перейменування. */
    public static final class RenameCreator extends OperationCreator {
        @Override
        protected FileOperation createOperation(OperationRequest r, OperationContext context) {
            Path source = r.sources().getFirst();
            return new RenameOperation(source, r.newName(), context);
        }
    }

    /** Творець видалення. */
    public static final class DeleteCreator extends OperationCreator {
        @Override
        protected FileOperation createOperation(OperationRequest r, OperationContext context) {
            return new DeleteOperation(r.sources(), context);
        }
    }

    /** Творець створення каталогу. */
    public static final class MkdirCreator extends OperationCreator {
        @Override
        protected FileOperation createOperation(OperationRequest r, OperationContext context) {
            return new MkdirOperation(r.sources().getFirst(), context);
        }
    }

    /** Творець пошуку. */
    public static final class SearchCreator extends OperationCreator {
        @Override
        protected FileOperation createOperation(OperationRequest r, OperationContext context) {
            return new SearchOperation(r.criteria(), context);
        }
    }
}
