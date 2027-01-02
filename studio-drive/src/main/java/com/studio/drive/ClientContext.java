package com.studio.drive;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.studio.drive.audio.Capture;

/** Engine-issued identity. Two callers using the same display name are still distinct owners. */
public final class ClientContext implements AutoCloseable {
    final String id = UUID.randomUUID().toString();
    final String actor;
    final Map<String, Capture> captures = new LinkedHashMap<>();
    private final ArrayDeque<String> notices = new ArrayDeque<>();
    private final DriveEngine engine;
    volatile boolean disconnected;

    ClientContext(DriveEngine engine, String actor) {
        this.engine = engine;
        this.actor = actor;
    }

    public String id() {
        return id;
    }

    synchronized void notice(String text) {
        if (notices.size() == 100) {
            notices.removeFirst();
        }
        notices.add(text);
    }

    public synchronized List<String> drainNotices() {
        List<String> result = List.copyOf(notices);
        notices.clear();
        return result;
    }

    @Override
    public void close() {
        engine.disconnect(this);
    }
}
