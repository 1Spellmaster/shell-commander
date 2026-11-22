package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.fs.DirectoryObject;
import io.github.spellmaster.shell.server.fs.FileObject;
import io.github.spellmaster.shell.server.fs.FileSystemService;
import io.github.spellmaster.shell.server.fs.FsException;
import io.github.spellmaster.shell.server.fs.FsObject;
import io.github.spellmaster.shell.server.interpreter.Terms.DateTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.MaskTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.NameTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.NumberTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.PathTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.SizeTerm;
import io.github.spellmaster.shell.server.interpreter.Terms.TypesTerm;
import io.github.spellmaster.shell.server.util.MessageParts;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Нетермінальні вирази — команди мови оболонки. Кожна команда складається з термінальних виразів. */
public final class Commands {

    /** Символів JSON на об'єкт каталогу, крім імені та шляху: назви полів, розмір, час. */
    private static final int ENTRY_OVERHEAD = 130;

    private Commands() {
    }

    /** Команда мови оболонки: її інтерпретація виконує дію й надсилає відповідь клієнту. */
    public sealed interface Command extends Expression<Void>
            permits Cd, Dir, Drives, Copy, Move, Rename, Delete, Mkdir, Find,
            BookmarkList, BookmarkAdd, BookmarkGo, BookmarkDelete, Log, Help {
    }

    /** {@code cd <каталог>}. */
    public record Cd(PathTerm directory) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            replyListing(context, directory.interpret(context));
            return null;
        }
    }

    /** {@code dir [<каталог>]}. */
    public record Dir(PathTerm directory) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            Path path = directory != null ? directory.interpret(context) : context.currentDirectory()
                    .orElseThrow(() -> new CommandException(ErrorCode.INVALID_ARGUMENT, "Каталог не задано"));
            replyListing(context, path);
            return null;
        }
    }

    /** {@code drives}. */
    public record Drives() implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.reply(new DrivesResponse(context.requestId(),
                    context.fileSystem().drives().stream().map(d -> d.toInfo()).toList()));
            return null;
        }
    }

    /** {@code copy <джерело>... <призначення>}. */
    public record Copy(List<PathTerm> sources, PathTerm target) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.operations().copy(paths(context, sources), target.interpret(context));
            return null;
        }
    }

    /** {@code move <джерело>... <призначення>}. */
    public record Move(List<PathTerm> sources, PathTerm target) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.operations().move(paths(context, sources), target.interpret(context));
            return null;
        }
    }

    /** {@code ren <об'єкт> <нове ім'я>}. */
    public record Rename(PathTerm source, NameTerm newName) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.operations().rename(source.interpret(context), newName.interpret(context));
            return null;
        }
    }

    /** {@code del <об'єкт>...}. */
    public record Delete(List<PathTerm> targets) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.operations().delete(paths(context, targets));
            return null;
        }
    }

    /** {@code mkdir <каталог>}. */
    public record Mkdir(PathTerm directory) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.operations().mkdir(directory.interpret(context));
            return null;
        }
    }

    /**
     * {@code find <маска> [in <каталог>] [-size від..до] [-date від..до] [-norec]}.
     * Будь-яка межа діапазону може бути відсутня: {@code -size 1m..}, {@code -date ..31.12.2026}.
     */
    public record Find(MaskTerm mask, PathTerm in, SizeTerm minSize, SizeTerm maxSize,
                       DateTerm from, DateTerm to, boolean recursive) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            SearchCriteria criteria = new SearchCriteria();
            criteria.setMask(mask.interpret(context).toString());
            Path start = in != null ? in.interpret(context) : context.currentDirectory()
                    .orElseThrow(() -> new CommandException(ErrorCode.INVALID_ARGUMENT,
                            "Не задано каталог пошуку (find <маска> in <каталог>)"));
            criteria.setStartDirectory(start.toString());
            criteria.setMinSize(minSize != null ? minSize.interpret(context) : null);
            criteria.setMaxSize(maxSize != null ? maxSize.interpret(context) : null);
            criteria.setModifiedFrom(from != null ? from.interpret(context) : null);
            criteria.setModifiedTo(to != null ? to.interpret(context) : null);
            criteria.setRecursive(recursive);
            try {
                criteria.validate();
            } catch (IllegalArgumentException e) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT, e.getMessage());
            }
            context.operations().find(criteria);
            return null;
        }
    }

    /** {@code bookmark [list]}. */
    public record BookmarkList() implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.reply(new BookmarksResponse(context.requestId(), context.bookmarks()));
            return null;
        }
    }

    /** {@code bookmark add <назва> [<каталог>]} — за замовчуванням поточний каталог. */
    public record BookmarkAdd(NameTerm name, PathTerm directory) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            String n = name.interpret(context);
            Path path = directory != null ? directory.interpret(context) : context.currentDirectory()
                    .orElseThrow(() -> new CommandException(ErrorCode.INVALID_ARGUMENT, "Каталог закладки не задано"));
            try {
                context.fileSystem().directory(path.toString());
            } catch (FsException e) {
                throw new CommandException(e.code(), e.getMessage());
            }
            context.addBookmark(n, path);
            context.reply(new BookmarksResponse(context.requestId(), context.bookmarks()));
            return null;
        }
    }

    /** {@code bookmark go <назва>} — вміст каталогу закладки. */
    public record BookmarkGo(NameTerm name) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            Bookmark b = require(context, name.interpret(context));
            replyListing(context, Path.of(b.path()));
            return null;
        }
    }

    /** {@code bookmark del <назва>}. */
    public record BookmarkDelete(NameTerm name) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            context.deleteBookmark(require(context, name.interpret(context)).id());
            context.reply(new BookmarksResponse(context.requestId(), context.bookmarks()));
            return null;
        }
    }

    /** {@code log [-from <дата>] [-to <дата>] [-type ...] [-limit <n>]}; кінцева дата — включно. */
    public record Log(DateTerm from, DateTerm to, TypesTerm types, NumberTerm limit) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            LocalDate fromDate = from != null ? from.interpret(context) : null;
            LocalDate toDate = to != null ? to.interpret(context) : null;
            if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Початкова дата пізніша за кінцеву");
            }
            Instant start = fromDate != null ? fromDate.atStartOfDay(context.zone()).toInstant() : null;
            Instant end = toDate != null ? toDate.plusDays(1).atStartOfDay(context.zone()).toInstant() : null;
            int count = limit != null ? limit.interpret(context) : LogFilter.DEFAULT_LIMIT;
            if (count > LogFilter.MAX_LIMIT) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT, "За один запит можна переглянути не більше "
                        + LogFilter.MAX_LIMIT + " записів журналу; уточніть період або тип операції");
            }
            LogFilter filter = new LogFilter(start, end, types != null ? types.interpret(context) : Set.of(), count);
            context.reply(new LogResponse(context.requestId(), context.log(filter)));
            return null;
        }
    }

    /** {@code help [<команда>]}. */
    public record Help(String topic) implements Command {
        @Override
        public Void interpret(Context context) throws CommandException {
            String text = topic == null ? CommandCatalog.overview() : CommandCatalog.find(topic)
                    .map(CommandCatalog::details)
                    .orElseThrow(() -> new CommandException(ErrorCode.INVALID_ARGUMENT,
                            "Невідома команда «" + topic + "»"));
            context.reply(new TextResponse(context.requestId(), text));
            return null;
        }
    }

    // ------------------------------------------------------------------ спільні дії

    private static List<Path> paths(Context context, List<PathTerm> terms) throws CommandException {
        List<Path> result = new ArrayList<>(terms.size());
        for (PathTerm t : terms) {
            result.add(t.interpret(context));
        }
        return result;
    }

    private static Bookmark require(Context context, String name) throws CommandException {
        return context.bookmark(name).orElseThrow(() ->
                new CommandException(ErrorCode.NOT_FOUND, "Закладку «" + name + "» не знайдено"));
    }

    /** Надсилає вміст каталогу (відповідь на cd, dir, bookmark go); великий — частинами. */
    static void replyListing(Context context, Path directory) throws CommandException {
        FileSystemService.Listing listing;
        try {
            listing = context.fileSystem().list(directory.toString());
        } catch (FsException e) {
            throw new CommandException(e.code(), e.getMessage(), e);
        }
        List<FileInfo> entries = new ArrayList<>(listing.entries().size());
        for (FsObject o : listing.entries()) {
            switch (o) {
                case FileObject f -> entries.add(f.toInfo());
                case DirectoryObject d -> entries.add(d.toInfo());
                default -> { }  // диски не бувають вмістом каталогу
            }
        }
        String path = listing.path().toString();
        String parent = listing.parent() != null ? listing.parent().toString() : null;
        List<List<FileInfo>> parts = MessageParts.split(entries,
                f -> f.name().length() + f.path().length() + ENTRY_OVERHEAD);
        for (int i = 0; i < parts.size(); i++) {
            context.reply(new DirectoryResponse(context.requestId(), path, parent, parts.get(i), i < parts.size() - 1));
        }
    }
}
