package br.uff.tutoria.gateway.auth;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Emite JWT HS256 (issuer sistema-tutoria, subject = username). */
@Service
public class TokenService {

    private final JwtEncoder encoder;
    private final String issuer;
    private final long ttlSegundos;

    public TokenService(JwtEncoder encoder,
            @Value("${tutoria.jwt.issuer:sistema-tutoria}") String issuer,
            @Value("${tutoria.jwt.ttl-seconds:3600}") long ttlSegundos) {
        this.encoder = encoder;
        this.issuer = issuer;
        this.ttlSegundos = ttlSegundos;
    }

    public TokenResponse emitir(String username) {
        Instant agora = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(username)
                .issuedAt(agora)
                .expiresAt(agora.plusSeconds(ttlSegundos))
                .build();
        String token = encoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new TokenResponse(token, "Bearer", ttlSegundos, username);
    }
}
