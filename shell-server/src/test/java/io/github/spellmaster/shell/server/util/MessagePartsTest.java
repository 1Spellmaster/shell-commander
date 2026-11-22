package io.github.spellmaster.shell.server.util;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagePartsTest {

    @Test
    void emptyListIsOneEmptyPart() {
        assertEquals(List.of(List.of()), MessageParts.split(List.<String>of(), String::length));
    }

    @Test
    void orderAndItemsArePreserved() {
        List<Integer> items = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            items.add(i);
        }

        List<List<Integer>> parts = MessageParts.split(items, i -> MessageParts.CHARS / 3);

        assertEquals(334, parts.size());
        assertEquals(items, parts.stream().flatMap(List::stream).toList());
    }

    @Test
    void itemLargerThanPartGoesAlone() {
        assertEquals(List.of(List.of(1), List.of(2), List.of(3)),
                MessageParts.split(List.of(1, 2, 3), i -> i == 2 ? MessageParts.CHARS + 1 : MessageParts.CHARS));
    }

    /** Найгірше для JSON: символ, що записується шістьма. */
    @Test
    void worstCasePartFitsIntoMessage() {
        String name = "\u2028".repeat(255);
        FileInfo info = new FileInfo(name, name, false, Long.MAX_VALUE,
                Instant.parse("2026-11-22T10:15:30.123456700Z"), false);
        List<FileInfo> all = new ArrayList<>();
        for (long used = 0; used < 2 * MessageParts.CHARS; used += 2 * name.length() + 130) {
            all.add(info);
        }

        for (List<FileInfo> part : MessageParts.split(all, f -> f.name().length() + f.path().length() + 130L)) {
            String json = new JsonCodec().encode(new DirectoryResponse(1, "C:\\", null, part, true));
            assertTrue(json.length() <= Protocol.MAX_MESSAGE_LENGTH, "символів: " + json.length());
        }
    }
}
