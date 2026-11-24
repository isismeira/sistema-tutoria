package br.uff.tutoria.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.SecretKey;

import br.uff.tutoria.gateway.messaging.PerguntaMessage;
import br.uff.tutoria.gateway.messaging.RespostaMessage;
import br.uff.tutoria.gateway.stream.SseRegistry;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Teste de integração sem broker: RabbitTemplate mockado e listener AMQP desligado. */
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "tutoria.rate-limit.perguntas-por-minuto=5",
        "tutoria.rate-limit.global-perguntas-por-minuto=1000",
        "tutoria.rate-limit.login-por-minuto=10",
        "tutoria.rate-limit.registro-por-minuto-ip=20"
})
@AutoConfigureMockMvc
class GatewayIntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired JsonMapper json;
    @Autowired SseRegistry registry;
    @Autowired SecretKey jwtSecretKey;
    @MockitoBean RabbitTemplate rabbitTemplate;

    @BeforeEach
    void resetMock() {
        reset(rabbitTemplate);
        confirmar(true, false);
    }

    /** Simula o broker: completa o future do CorrelationData (ack/nack) e opcionalmente devolve a mensagem. */
    private void confirmar(boolean ack, boolean devolvida) {
        doAnswer(inv -> {
            CorrelationData cd = inv.getArgument(4);
            if (devolvida) {
                cd.setReturned(new org.springframework.amqp.core.ReturnedMessage(
                        new org.springframework.amqp.core.Message(new byte[0]), 312, "NO_ROUTE", "x", "y"));
            }
            cd.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "nack"));
            return null;
        }).when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    private static String novoUsuario() {
        return "user" + SEQ.incrementAndGet() + "_" + UUID.randomUUID().toString().substring(0, 6);
    }

    private String registrar(String username) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/registrar").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"segredo1\"}".formatted(username)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asString();
    }

    /** Cada requisição de auth vem de um IP distinto, para o limite por IP não interferir nos outros testes. */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor ipNovo() {
        return ipFixo("10.1." + (SEQ.incrementAndGet() % 250) + "." + (int) (Math.random() * 250));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor ipFixo(String ip) {
        return req -> {
            req.setRemoteAddr(ip);
            return req;
        };
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder perguntar(String token,
            String corpo) {
        var b = post("/api/perguntas").contentType(MediaType.APPLICATION_JSON).content(corpo);
        return token == null ? b : b.header("Authorization", bearer(token));
    }

    // ---------- auth ----------

    @Test
    void loginComSeedRetornaToken() throws Exception {
        mvc.perform(post("/api/auth/login").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"aluno\",\"password\":\"aluno123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.username").value("aluno"));
    }

    @Test
    void loginComSenhaErradaRetorna401ProblemDetail() throws Exception {
        mvc.perform(post("/api/auth/login").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"aluno\",\"password\":\"errada\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    void loginDeUsuarioInexistenteRetorna401() throws Exception {
        mvc.perform(post("/api/auth/login").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"fantasma\",\"password\":\"qualquer1\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registrarRetorna201ComTokenEDepoisLoginFunciona() throws Exception {
        String u = novoUsuario();
        registrar(u);
        mvc.perform(post("/api/auth/login").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"segredo1\"}".formatted(u)))
                .andExpect(status().isOk());
    }

    @Test
    void registrarDuplicadoRetorna409() throws Exception {
        String u = novoUsuario();
        registrar(u);
        mvc.perform(post("/api/auth/registrar").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"outrasenha\"}".formatted(u)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void registrarComDadosInvalidosRetorna400() throws Exception {
        for (String corpo : new String[] {
                "{\"username\":\"ab\",\"password\":\"segredo1\"}",
                "{\"username\":\"nome invalido!\",\"password\":\"segredo1\"}",
                "{\"username\":\"valido\",\"password\":\"123\"}",
                "{}",
                "isto nao e json" }) {
            mvc.perform(post("/api/auth/registrar").with(ipNovo()).contentType(MediaType.APPLICATION_JSON).content(corpo))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    @Test
    void senhaAcimaDe72BytesUtf8Retorna400EComExatos72Funciona() throws Exception {
        // 37 x "é" = 74 bytes (37 caracteres): passaria num limite por caracteres, mas estoura o BCrypt
        String longa = "é".repeat(37);
        mvc.perform(post("/api/auth/registrar").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(novoUsuario(), longa)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("72 bytes")));
        mvc.perform(post("/api/auth/login").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"aluno\",\"password\":\"%s\"}".formatted("a".repeat(73))))
                .andExpect(status().isBadRequest());
        String u = novoUsuario();
        String exata = "a".repeat(72);
        mvc.perform(post("/api/auth/registrar").with(ipNovo()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(u, exata)))
                .andExpect(status().isCreated());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder login(String user, String senha,
            org.springframework.test.web.servlet.request.RequestPostProcessor ip) {
        return post("/api/auth/login").with(ip).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, senha));
    }

    @Test
    void loginELimitadoPorUsuarioMaisIpEUmIpCompartilhadoNaoBloqueiaOutrosUsuarios() throws Exception {
        String alvo = novoUsuario();
        String outro = novoUsuario();
        registrar(alvo);
        registrar(outro);
        var ipCompartilhado = ipFixo("203.0.113.77"); // ex.: todos os clientes atrás do NAT do Docker Desktop
        for (int i = 0; i < 10; i++) {
            mvc.perform(login(alvo, "errada1", ipCompartilhado)).andExpect(status().isUnauthorized());
        }
        mvc.perform(login(alvo, "segredo1", ipCompartilhado))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        // mesmo IP, outro usuário: passa
        mvc.perform(login(outro, "segredo1", ipCompartilhado)).andExpect(status().isOk());
        // mesmo usuário, outro IP: passa
        mvc.perform(login(alvo, "segredo1", ipFixo("203.0.113.78"))).andExpect(status().isOk());
    }

    @Test
    void registroELimitadoPorIpComPropriedadeSeparada() throws Exception {
        var ip = ipFixo("203.0.113.99");
        for (int i = 0; i < 20; i++) {
            mvc.perform(post("/api/auth/registrar").with(ip).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"%s\",\"password\":\"segredo1\"}".formatted(novoUsuario())))
                    .andExpect(status().isCreated());
        }
        mvc.perform(post("/api/auth/registrar").with(ip).contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"segredo1\"}".formatted(novoUsuario())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        // o limite de registro não afeta o login do mesmo IP
        mvc.perform(login("aluno", "aluno123", ip)).andExpect(status().isOk());
    }

    // ---------- perguntas ----------

    @Test
    void perguntarSemTokenRetorna401ProblemDetailJson() throws Exception {
        mvc.perform(perguntar(null, "{\"pergunta\":\"oi\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    void perguntarComTokenInvalidoRetorna401() throws Exception {
        mvc.perform(perguntar("lixo.lixo.lixo", "{\"pergunta\":\"oi\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void perguntarComTokenAssinadoComOutroSegredoRetorna401() throws Exception {
        var outraChave = new javax.crypto.spec.SecretKeySpec(
                "outro-segredo-com-mais-de-32-bytes-aqui!".getBytes(), "HmacSHA256");
        var enc = new NimbusJwtEncoder(new ImmutableSecret<>(outraChave));
        Instant agora = Instant.now();
        String falso = enc.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("sistema-tutoria").subject("aluno").issuedAt(agora)
                        .expiresAt(agora.plusSeconds(60)).build())).getTokenValue();
        mvc.perform(perguntar(falso, "{\"pergunta\":\"oi\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenExpiradoHaPoucosSegundosJaEhRejeitadoSemToleranciaDeRelogio() throws Exception {
        var enc = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
        Instant agora = Instant.now();
        String token = enc.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("sistema-tutoria").subject("aluno")
                        .issuedAt(agora.minusSeconds(30)).expiresAt(agora.minusSeconds(10)).build())).getTokenValue();
        mvc.perform(get("/api/stream").header("Authorization", bearer(token))).andExpect(status().isUnauthorized());
    }

    @Test
    void perguntarComTokenDeOutroIssuerRetorna401() throws Exception {
        var enc = new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
        Instant agora = Instant.now();
        String token = enc.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().issuer("outro-emissor").subject("aluno").issuedAt(agora)
                        .expiresAt(agora.plusSeconds(60)).build())).getTokenValue();
        mvc.perform(perguntar(token, "{\"pergunta\":\"oi\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void perguntarComTokenRetorna202EPublicaComUserIdDoSubjectIgnorandoOCorpo() throws Exception {
        String u = novoUsuario();
        String token = registrar(u);

        MvcResult r = mvc.perform(perguntar(token, "{\"pergunta\":\"  O que é escopo?  \",\"userId\":\"hacker\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("ENFILEIRADA"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty())
                .andExpect(jsonPath("$.criadaEm").isNotEmpty())
                .andReturn();
        String correlationId = json.readTree(r.getResponse().getContentAsString()).get("correlationId").asString();

        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq("perguntas.exchange"), eq("pergunta.nova"), payload.capture(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        PerguntaMessage publicada = (PerguntaMessage) payload.getValue();
        assertThat(publicada.userId()).isEqualTo(u);
        assertThat(publicada.correlationId()).isEqualTo(correlationId);
        assertThat(publicada.pergunta()).isEqualTo("O que é escopo?");
        assertThat(publicada.criadaEm()).isNotNull();
    }

    @Test
    void perguntaInvalidaRetorna400() throws Exception {
        String token = registrar(novoUsuario());
        mvc.perform(perguntar(token, "{\"pergunta\":\"   \"}")).andExpect(status().isBadRequest());
        mvc.perform(perguntar(token, "{\"pergunta\":\"" + "x".repeat(2001) + "\"}")).andExpect(status().isBadRequest());
        mvc.perform(perguntar(token, "{\"pergunta\":\"" + "x".repeat(2000) + "\"}")).andExpect(status().isAccepted());
    }

    @Test
    void excederOLimiteRetorna429ComRetryAfter() throws Exception {
        String token = registrar(novoUsuario());
        for (int i = 0; i < 5; i++) {
            mvc.perform(perguntar(token, "{\"pergunta\":\"pergunta " + i + "\"}")).andExpect(status().isAccepted());
        }
        mvc.perform(perguntar(token, "{\"pergunta\":\"a sexta\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(429));

        // outro usuário não é afetado
        mvc.perform(perguntar(registrar(novoUsuario()), "{\"pergunta\":\"ok\"}")).andExpect(status().isAccepted());
    }

    @Test
    void nackDoBrokerRetorna503() throws Exception {
        confirmar(false, false);
        mvc.perform(perguntar(registrar(novoUsuario()), "{\"pergunta\":\"oi\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("nack"))));
    }

    @Test
    void mensagemDevolvidaPeloBrokerRetorna503() throws Exception {
        confirmar(true, true);
        mvc.perform(perguntar(registrar(novoUsuario()), "{\"pergunta\":\"oi\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    // ---------- stream SSE ----------

    @Test
    void streamSemTokenRetorna401() throws Exception {
        mvc.perform(get("/api/stream")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void streamEnviaConectadoRespostaEPingEOAsyncDispatchEhPermitido() throws Exception {
        String u = novoUsuario();
        String token = registrar(u);

        MvcResult result = mvc.perform(get("/api/stream").header("Authorization", bearer(token))
                .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        registry.entregar(new RespostaMessage("corr-sse", u, "p", "texto **md**", "CONCLUIDA", null, 1,
                Instant.parse("2026-11-24T16:00:07Z")));
        registry.heartbeat();

        String corpo = result.getResponse().getContentAsString();
        assertThat(result.getResponse().getContentType()).startsWith("text/event-stream");
        assertThat(corpo).contains("event:conectado").contains("\"userId\":\"" + u + "\"");
        assertThat(corpo).contains("event:resposta").contains("id:corr-sse")
                .contains("\"respondidaEm\":\"2026-11-24T16:00:07Z\"").contains("\"status\":\"CONCLUIDA\"");
        assertThat(corpo).contains(":ping");

        // Despacho ASYNC (ao fechar o stream) não pode ser barrado pelo Spring Security.
        registry.encerrar();
        mvc.perform(asyncDispatch(result)).andExpect(status().isOk());
    }

    @Test
    void respostaDeOutroUsuarioNaoApareceNoStream() throws Exception {
        String u = novoUsuario();
        MvcResult result = mvc.perform(get("/api/stream").header("Authorization", bearer(registrar(u))))
                .andExpect(request().asyncStarted()).andReturn();

        registry.entregar(new RespostaMessage("corr-alheia", "outra-pessoa", "p", "segredo", "CONCLUIDA", null, 1,
                Instant.now()));

        assertThat(result.getResponse().getContentAsString()).doesNotContain("corr-alheia").doesNotContain("segredo");
    }

    @Test
    void pendenteEhDescarregadoQuandoOUsuarioConecta() throws Exception {
        String u = novoUsuario();
        String token = registrar(u);
        registry.entregar(new RespostaMessage("corr-pend", u, "p", "chegou offline", "CONCLUIDA", null, 1,
                Instant.now()));

        MvcResult result = mvc.perform(get("/api/stream").header("Authorization", bearer(token)))
                .andExpect(request().asyncStarted()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("event:conectado").contains("id:corr-pend")
                .contains("chegou offline");
    }

    @Test
    void corsPermiteAsOrigensConfiguradas() throws Exception {
        mvc.perform(options("/api/perguntas").header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
        mvc.perform(options("/api/perguntas").header("Origin", "http://malicioso.example")
                .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}
