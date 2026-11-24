package br.uff.tutoria.gateway.stream;

import java.time.Duration;
import java.time.Instant;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class StreamController {

    private final SseRegistry registry;

    public StreamController(SseRegistry registry) {
        this.registry = registry;
    }

    /**
     * O stream dura no máximo até a expiração do JWT: ao terminar, o cliente reconecta com o token
     * vencido, recebe 401 e faz logout.
     */
    @GetMapping("/api/stream")
    public ResponseEntity<SseEmitter> stream(@AuthenticationPrincipal Jwt jwt) {
        Instant exp = jwt.getExpiresAt();
        long restanteMs = exp == null ? 0L : Math.max(1L, Duration.between(Instant.now(), exp).toMillis());
        SseEmitter emitter = registry.registrar(jwt.getSubject(), restanteMs);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                .header("X-Accel-Buffering", "no") // evita buffer em proxies nginx
                .body(emitter);
    }
}
