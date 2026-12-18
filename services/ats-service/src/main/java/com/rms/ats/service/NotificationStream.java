package com.rms.ats.service;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Component
public class NotificationStream {
    private final ConcurrentHashMap<UUID, Set<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID recipientId) {
        var emitter = new SseEmitter(300_000L);
        emitter.onCompletion(() -> remove(recipientId, emitter));
        emitter.onTimeout(() -> remove(recipientId, emitter));
        emitter.onError(error -> remove(recipientId, emitter));
        subscribers.compute(recipientId, (id, existing) -> {
            Set<SseEmitter> connections = existing == null ? ConcurrentHashMap.newKeySet() : existing;
            connections.add(emitter);
            return connections;
        });
        send(recipientId, emitter, SseEmitter.event().data("ready"));
        return emitter;
    }

    @TransactionalEventListener
    public void notifyRecipient(NotificationSaved event) {
        var connections = subscribers.get(event.recipientId());
        if (connections != null) {
            connections.forEach(emitter -> send(event.recipientId(), emitter, SseEmitter.event().data("changed")));
        }
    }

    @Scheduled(fixedDelay = 20_000)
    public void heartbeat() {
        subscribers.forEach((id, connections) -> connections.forEach(
                emitter -> send(id, emitter, SseEmitter.event().comment("heartbeat"))));
    }

    private void send(UUID recipientId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException error) {
            remove(recipientId, emitter);
            emitter.complete();
        }
    }

    private void remove(UUID recipientId, SseEmitter emitter) {
        subscribers.computeIfPresent(recipientId, (id, connections) -> {
            connections.remove(emitter);
            return connections.isEmpty() ? null : connections;
        });
    }

    public record NotificationSaved(UUID recipientId) {}
}
