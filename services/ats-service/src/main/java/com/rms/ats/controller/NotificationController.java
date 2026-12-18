package com.rms.ats.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.rms.ats.config.RequestContext;
import com.rms.ats.entity.Notification;
import com.rms.ats.service.NotificationService;
import com.rms.ats.service.NotificationStream;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService service;
    private final NotificationStream stream;

    public NotificationController(NotificationService service, NotificationStream stream) {
        this.service = service;
        this.stream = stream;
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> stream() {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Accel-Buffering", "no").body(stream.subscribe(RequestContext.userId()));
    }

    @GetMapping
    List<Notification> list() {
        return service.list();
    }

    @GetMapping("/unread-count")
    Map<String, Long> unreadCount() {
        return Map.of("count", service.unreadCount());
    }

    @PatchMapping("/{id}/read")
    Notification markRead(@PathVariable UUID id) {
        return service.markRead(id);
    }

    @PatchMapping("/read-all")
    Map<String, Integer> markAllRead() {
        return Map.of("updated", service.markAllRead());
    }
}
