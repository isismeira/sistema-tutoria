package br.uff.tutoria.gateway.auth;

import br.uff.tutoria.gateway.config.RateLimitConfig;
import br.uff.tutoria.gateway.pergunta.RateLimiter;
import br.uff.tutoria.gateway.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserStore usuarios;
    private final TokenService tokens;
    private final RateLimiter limiteLogin;
    private final RateLimiter limiteRegistro;

    public AuthController(UserStore usuarios, TokenService tokens,
            @Qualifier(RateLimitConfig.LOGIN) RateLimiter limiteLogin,
            @Qualifier(RateLimitConfig.REGISTRO_POR_IP) RateLimiter limiteRegistro) {
        this.usuarios = usuarios;
        this.tokens = tokens;
        this.limiteLogin = limiteLogin;
        this.limiteRegistro = limiteRegistro;
    }

    /**
     * Com forward-headers-strategy=native, getRemoteAddr já reflete o X-Forwarded-For do nginx. Em Docker
     * Desktop todos os clientes podem parecer o mesmo IP, por isso o login é limitado por (username + IP),
     * e não só por IP; o registro (que cria usuários) é limitado por IP.
     */
    private static void limitar(RateLimiter limiter, String chave) {
        long espera = limiter.tentar(chave);
        if (espera > 0) {
            throw ApiException.limiteExcedido(espera);
        }
    }

    @PostMapping("/registrar")
    public ResponseEntity<TokenResponse> registrar(@Valid @RequestBody RegistroRequest req,
            HttpServletRequest http) {
        limitar(limiteRegistro, http.getRemoteAddr());
        if (!usuarios.registrar(req.username(), req.password())) {
            throw ApiException.conflito("O usuário '" + req.username() + "' já existe.");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(tokens.emitir(req.username()));
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody CredenciaisRequest req, HttpServletRequest http) {
        limitar(limiteLogin, req.username() + "|" + http.getRemoteAddr());
        if (!usuarios.credenciaisValidas(req.username(), req.password())) {
            throw ApiException.naoAutorizado("Usuário ou senha inválidos.");
        }
        return tokens.emitir(req.username());
    }
}
