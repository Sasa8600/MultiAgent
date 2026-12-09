package com.eveningcodes.payops.orchestration;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Fan-out of server-sent events to every connected dashboard. */
@Component
public class EventBus {

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(t -> emitters.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("hello").data("connected"));
        } catch (IOException | RuntimeException e) {
            emitters.remove(emitter);
        }
        return emitter;
    }

    public void publish(String event, Object data) {
        for (SseEmitter e : emitters) {
            try {
                synchronized (e) {
                    e.send(SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON));
                }
            } catch (IOException | RuntimeException ex) {
                emitters.remove(e);
            }
        }
    }
}
