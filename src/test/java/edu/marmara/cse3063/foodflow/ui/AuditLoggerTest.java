package edu.marmara.cse3063.foodflow.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuditLoggerTest
{
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T21:30:00Z"), ZoneOffset.UTC);

    @TempDir
    Path directory;

    @Test
    void writesOperationsAndRefusalsToTheFileAndCreatesItsFolder() throws Exception
    {
        Path file = directory.resolve("logs").resolve("foodflow.log");
        try (AuditLogger logger = new AuditLogger(file, CLOCK))
        {
            logger.logOperation("courier C01", "Go online", "no order assigned");
            logger.logRefusal("owner R01", "Accept order", "Only a PLACED order can be accepted.");
        }

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        assertEquals("2026-11-20 21:30:00 OPERATION courier C01 | Go online | no order assigned", lines.get(0));
        assertEquals("2026-11-20 21:30:00 REFUSAL owner R01 | Accept order | Only a PLACED order can be accepted.", lines.get(1));
    }

    @Test
    void appendsAcrossRuns() throws Exception
    {
        Path file = directory.resolve("foodflow.log");
        try (AuditLogger first = new AuditLogger(file, CLOCK))
        {
            first.logOperation("customer a@example.com", "Log in", "A");
        }
        try (AuditLogger second = new AuditLogger(file, CLOCK))
        {
            second.logOperation("customer b@example.com", "Log in", "B");
        }

        assertEquals(2, Files.readAllLines(file, StandardCharsets.UTF_8).size());
    }

    @Test
    void missingPathOrClockIsRefused()
    {
        assertThrows(IllegalArgumentException.class, () -> new AuditLogger(null, CLOCK));
        assertThrows(IllegalArgumentException.class, () -> new AuditLogger(directory.resolve("foodflow.log"), null));
    }
}
