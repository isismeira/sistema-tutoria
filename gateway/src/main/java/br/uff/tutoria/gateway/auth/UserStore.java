package br.uff.tutoria.gateway.auth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Usuários em memória (username -> hash BCrypt). Perdidos ao reiniciar; só o seed volta. */
@Component
public class UserStore {

    private static final Logger log = LoggerFactory.getLogger(UserStore.class);

    private final Map<String, String> usuarios = new ConcurrentHashMap<>();
    private final PasswordEncoder encoder;
    /** Hash descartável: evita diferença de tempo entre usuário inexistente e senha errada. */
    private final String hashFalso;

    public UserStore(PasswordEncoder encoder,
            @Value("${tutoria.users.seed-username:aluno}") String seedUsername,
            @Value("${tutoria.users.seed-password:aluno123}") String seedPassword) {
        this.encoder = encoder;
        this.hashFalso = encoder.encode("senha-inexistente");
        if (!seedUsername.isBlank()) {
            usuarios.put(seedUsername, encoder.encode(seedPassword));
            log.info("Usuário de seed '{}' criado.", seedUsername);
        }
    }

    /** @return true se criou; false se o username já existia. */
    public boolean registrar(String username, String senha) {
        return usuarios.putIfAbsent(username, encoder.encode(senha)) == null;
    }

    public boolean credenciaisValidas(String username, String senha) {
        String hash = usuarios.get(username);
        boolean ok = encoder.matches(senha, hash != null ? hash : hashFalso);
        return hash != null && ok;
    }
}
