package edu.marmara.cse3063.foodflow.ui;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Writes every operation and every refusal to the log file.
 *
 * <p>As a GRASP Pure Fabrication, the logger keeps file output out of the menus and the domain.
 */
public final class AuditLogger implements AutoCloseable
{
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Logger logger;
    private final FileHandler handler;

    /**
     * Opens the log file for appending, creating its folder if needed.
     *
     * @param logFilePath the log file, such as {@code logs/foodflow.log}
     * @param clock       the application clock that stamps each line
     * @throws UncheckedIOException if the file cannot be opened
     */
    public AuditLogger(Path logFilePath, Clock clock)
    {
        if (logFilePath == null || clock == null)
        {
            throw new IllegalArgumentException("Log file path and clock are required.");
        }
        try
        {
            Path folder = logFilePath.toAbsolutePath().getParent();
            if (folder != null)
            {
                Files.createDirectories(folder);
            }
            handler = new FileHandler(logFilePath.toString(), true);
        }
        catch (IOException exception)
        {
            throw new UncheckedIOException("Could not open " + logFilePath + ".", exception);
        }
        handler.setFormatter(new Formatter()
        {
            @Override
            public String format(LogRecord record)
            {
                LocalDateTime time = LocalDateTime.now(clock);
                return TIME.format(time) + " " + record.getMessage() + System.lineSeparator();
            }
        });
        logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(handler);
    }

    /**
     * Records a completed operation.
     *
     * @param actor  who did it, such as {@code customer alice@example.com} or {@code courier C01}
     * @param action what was done
     * @param detail what it affected
     */
    public void logOperation(String actor, String action, String detail)
    {
        logger.log(Level.INFO, "OPERATION " + actor + " | " + action + " | " + detail);
    }

    /**
     * Records a refused operation.
     *
     * @param actor  who tried it
     * @param action what was tried
     * @param reason why it was refused
     */
    public void logRefusal(String actor, String action, String reason)
    {
        logger.log(Level.WARNING, "REFUSAL " + actor + " | " + action + " | " + reason);
    }

    /** Flushes and closes the log file. */
    @Override
    public void close()
    {
        handler.close();
    }
}
