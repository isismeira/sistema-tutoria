package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClassificadorErroTest {

    @Test
    void transitorios() {
        assertThat(ClassificadorErro.transitorio(ErrosOpenAi.http429())).isTrue();
        assertThat(ClassificadorErro.transitorio(ErrosOpenAi.http500())).isTrue();
        assertThat(ClassificadorErro.transitorio(ErrosOpenAi.timeout())).isTrue();
        assertThat(ClassificadorErro.transitorio(new java.net.SocketTimeoutException("x"))).isTrue();
        assertThat(ClassificadorErro.transitorio(new RuntimeException("embrulho", ErrosOpenAi.http500()))).isTrue();
    }

    @Test
    void naoTransitorios() {
        assertThat(ClassificadorErro.transitorio(ErrosOpenAi.http401())).isFalse();
        assertThat(ClassificadorErro.transitorio(ErrosOpenAi.http400())).isFalse();
        assertThat(ClassificadorErro.transitorio(new IllegalStateException("bug"))).isFalse();
    }

    @Test
    void mensagensAmigaveisNaoVazamDetalhes() {
        assertThat(ClassificadorErro.mensagemAmigavel(ErrosOpenAi.http401(), 1)).contains("chave da API da OpenAI");
        assertThat(ClassificadorErro.mensagemAmigavel(ErrosOpenAi.http400(), 1)).contains("recusou");
        assertThat(ClassificadorErro.mensagemAmigavel(ErrosOpenAi.http500(), 3)).contains("3 tentativas");
        assertThat(ClassificadorErro.mensagemAmigavel(new IllegalStateException("sk-segredo"), 1))
                .doesNotContain("sk-segredo");
    }
}
