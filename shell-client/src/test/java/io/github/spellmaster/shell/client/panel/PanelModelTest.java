package io.github.spellmaster.shell.client.panel;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.NameMask;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** Вміст панелі: показ (ФВ-02), сортування (ФВ-12), виділення (ФВ-06), Prototype налаштувань. */
class PanelModelTest {

    private static final String DIR = "C:\\Дані";

    private final PanelModel model = new PanelModel();

    private static FileInfo file(String name, long size, String time) {
        return new FileInfo(name, DIR + "\\" + name, false, size, Instant.parse(time), false);
    }

    private static FileInfo dir(String name) {
        return new FileInfo(name, DIR + "\\" + name, true, 0, Instant.parse("2026-01-01T00:00:00Z"), false);
    }

    private static FileInfo hidden(String name) {
        return new FileInfo(name, DIR + "\\" + name, false, 1, Instant.parse("2026-01-01T00:00:00Z"), true);
    }

    private void showSample() {
        model.show(DIR, "C:\\", List.of(
                file("ялинка.png", 300, "2026-03-01T10:00:00Z"),
                file("Звіт.docx", 100, "2026-01-01T10:00:00Z"),
                dir("Їжак"),
                file("archive.tar.gz", 200, "2026-02-01T10:00:00Z"),
                dir("Архів"),
                file("README", 50, "2026-04-01T10:00:00Z"),
                hidden("desktop.ini")));
    }

    private List<String> names() {
        return model.rows().stream().map(e -> e.info().name()).toList();
    }

    @Test
    void parentRowFirstThenDirectoriesThenFilesInUkrainianOrder() {
        showSample();
        assertEquals(List.of("..", "Архів", "Їжак", "archive.tar.gz", "README", "Звіт.docx", "ялинка.png"), names());
        assertTrue(model.rows().getFirst().up());
        assertEquals("C:\\", model.rows().getFirst().info().path());
    }

    @Test
    void driveRootHasNoParentRow() {
        model.show("C:\\", null, List.of(dir("Windows")));
        assertEquals(List.of("Windows"), names());
    }

    @Test
    void sortingKeepsDirectoriesFirst() {
        showSample();
        model.sortBy(SortKey.SIZE, false);
        assertEquals(List.of("..", "Їжак", "Архів", "ялинка.png", "archive.tar.gz", "Звіт.docx", "README"), names(),
                "за спаданням каталоги лишаються зверху");
        model.sortBy(SortKey.MODIFIED, true);
        assertEquals(List.of("..", "Архів", "Їжак", "Звіт.docx", "archive.tar.gz", "ялинка.png", "README"), names());
        model.sortBy(SortKey.EXTENSION, true);
        assertEquals(List.of("..", "Архів", "Їжак", "README", "Звіт.docx", "archive.tar.gz", "ялинка.png"), names(),
                "без розширення — першим");
    }

    @Test
    void hiddenObjectsDependOnSetting() {
        showSample();
        assertFalse(names().contains("desktop.ini"));
        model.setShowHidden(true);
        assertTrue(names().contains("desktop.ini"));
        model.toggle(model.rows().stream().filter(e -> e.info().name().equals("desktop.ini")).findFirst().orElseThrow());
        model.setShowHidden(false);
        assertEquals(List.of(), model.marked(), "невидимий об'єкт не лишається виділеним");
    }

    @Test
    void markingByKeysMaskAndAll() {
        showSample();
        Entry up = model.rows().getFirst();
        model.toggle(up);
        assertFalse(model.isMarked(up), "«..» не виділяється");

        assertEquals(2, model.markByMask(NameMask.of("*.png;*.docx"), true, false));
        assertEquals(List.of("Звіт.docx", "ялинка.png"), model.marked().stream().map(FileInfo::name).toList());
        assertEquals(400, model.summary().markedBytes());

        assertEquals(1, model.markByMask(NameMask.of("*.png"), false, false));
        model.markAll();
        assertEquals(6, model.summary().markedCount());
        model.clearMarks();
        assertEquals(0, model.summary().markedCount());
        assertEquals(new PanelModel.Summary(2, 4, 0, 0), model.summary());
    }

    @Test
    void refreshKeepsMarksButOtherDirectoryClearsThem() {
        showSample();
        model.markByMask(NameMask.of("*.png;README"), true, false);
        model.show(DIR, "C:\\", List.of(file("ялинка.png", 300, "2026-03-01T10:00:00Z"), dir("Нова")));
        assertEquals(List.of("ялинка.png"), model.marked().stream().map(FileInfo::name).toList());
        model.show("C:\\Інше", "C:\\", List.of(file("ялинка.png", 1, "2026-03-01T10:00:00Z")));
        assertEquals(List.of(), model.marked());
    }

    @Test
    void settingsCopyIsIndependent() {
        showSample();
        model.sortBy(SortKey.SIZE, false);
        model.setShowHidden(true);
        PanelSettings copy = model.snapshot();
        assertNotSame(model.settings(), copy);
        assertEquals(model.settings(), copy);

        copy.setSortKey(SortKey.NAME);
        copy.setDirectory("D:\\");
        assertEquals(SortKey.SIZE, model.settings().getSortKey());
        assertEquals(DIR, model.settings().getDirectory());

        PanelModel other = new PanelModel();
        other.applyView(model.snapshot());
        assertEquals(SortKey.SIZE, other.settings().getSortKey());
        assertFalse(other.settings().isAscending());
        assertTrue(other.settings().isShowHidden());
    }

    @Test
    void tenThousandObjectsAreArrangedQuickly() {
        List<FileInfo> many = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            many.add(file("документ " + i + ".txt", i, "2026-01-01T10:00:00Z"));
        }
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), () -> {  // НФВ-01: разом із сервером — до 2 с
            model.show(DIR, "C:\\", many);
            model.sortBy(SortKey.SIZE, false);
            model.sortBy(SortKey.NAME, true);
        });
        assertEquals(10_001, model.rows().size());
    }
}
