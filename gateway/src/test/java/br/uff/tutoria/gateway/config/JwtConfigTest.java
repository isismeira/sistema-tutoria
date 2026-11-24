package br.uff.tutoria.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;

class JwtConfigTest {

    @Test
    void semSegredoGeraChaveAleatoriaDe256BitsDiferenteACadaBoot() {
        for (String vazio : new String[] { "", "   ", null }) {
            SecretKey k1 = JwtConfig.criarChave(vazio);
            SecretKey k2 = JwtConfig.criarChave(vazio);
            assertThat(k1.getEncoded()).hasSize(32).isNotEqualTo(k2.getEncoded());
            assertThat(k1.getAlgorithm()).isEqualTo("HmacSHA256");
        }
    }

    @Test
    void segredoFornecidoEhUsadoTalQual() {
        String segredo = "x".repeat(40);
        assertThat(JwtConfig.criarChave(segredo).getEncoded()).isEqualTo(segredo.getBytes());
    }

    @Test
    void segredoCurtoFalhaNaInicializacao() {
        assertThatThrownBy(() -> JwtConfig.criarChave("curto"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32 bytes");
    }
}
