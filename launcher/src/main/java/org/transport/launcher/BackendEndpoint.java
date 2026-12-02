package org.transport.launcher;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Local, secret-free discovery for a separately started frontend. */
final class BackendEndpoint implements AutoCloseable {
    private final Path file;
    private String published;

    BackendEndpoint(Path file) { this.file = file; }

    void publish(String gateway) throws IOException {
        String content = "pid=" + ProcessHandle.current().pid() + "\ngateway=" + gateway + "\n";
        Path temporary = Files.createTempFile(file.getParent(), ".transport-backend-", ".tmp");
        try {
            Files.writeString(temporary, content);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            published = content;
        } finally { Files.deleteIfExists(temporary); }
    }

    @Override public void close() {
        if (published == null) return;
        try {
            if (Files.exists(file) && published.equals(Files.readString(file))) Files.delete(file);
        } catch (IOException e) {
            System.err.println("Could not remove local backend discovery file; stopped processes are ignored by the frontend.");
        }
        published = null;
    }
}
