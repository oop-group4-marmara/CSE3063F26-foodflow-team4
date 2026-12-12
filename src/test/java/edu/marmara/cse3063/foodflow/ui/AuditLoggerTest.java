package edu.marmara.cse3063.foodflow.ui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuditLoggerTest
{
    @TempDir
    Path directory;

    @Test
    void writesOperationsAndRefusalsToTheFileAndCreatesItsFolder() throws Exception
    {
        Path file = directory.resolve("logs").resolve("foodflow.log");
        try (AuditLogger logger = new AuditLogger(file))
        {
            logger.logOperation("courier C01", "Go online", "no order assigned");
            logger.logRefusal("owner R01", "Accept order", "Only a PLACED order can be accepted.");
        }

        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).endsWith("OPERATION courier C01 | Go online | no order assigned"));
        assertTrue(lines.get(1).endsWith("REFUSAL owner R01 | Accept order | Only a PLACED order can be accepted."));
    }

    @Test
    void appendsAcrossRuns() throws Exception
    {
        Path file = directory.resolve("foodflow.log");
        try (AuditLogger first = new AuditLogger(file))
        {
            first.logOperation("customer a@example.com", "Log in", "A");
        }
        try (AuditLogger second = new AuditLogger(file))
        {
            second.logOperation("customer b@example.com", "Log in", "B");
        }

        assertEquals(2, Files.readAllLines(file, StandardCharsets.UTF_8).size());
    }

    @Test
    void missingPathIsRefused()
    {
        assertThrows(IllegalArgumentException.class, () -> new AuditLogger(null));
    }
}
