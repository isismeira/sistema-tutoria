# Sistema de Tutoria

Projeto acadêmico (UFF): um tutor de Ciência da Computação com respostas geradas por IA, construído com
**mensageria assíncrona**. O aluno envia uma pergunta pelo navegador; o **gateway** a valida, publica no
**RabbitMQ** e responde `202` na hora. Um **worker** consome a fila, consulta a **OpenAI** via **Spring AI** e publica a
resposta em outra fila. O gateway consome essa fila e entrega a resposta ao navegador do dono da pergunta por
**Server-Sent Events (SSE)**. Gateway e worker só se conhecem pelas mensagens: o gateway nem possui dependência do Spring AI.

## 1. Visão geral

```mermaid
flowchart LR
    R["React (frontend)"] -- "POST /api/perguntas (JWT)" --> G["Gateway<br/>Spring Boot"]
    G -- "pergunta.nova" --> PX(["perguntas.exchange"])
    PX --> PQ[["perguntas.queue"]]
    PQ --> W["Worker<br/>Spring Boot + Spring AI"]
    PQ -. "rejeitada / mensagem inválida" .-> DLX(["perguntas.dlx"])
    DLX --> DLQ[["perguntas.dlq"]]
    W -- "prompt" --> O["OpenAI"]
    O -- "resposta" --> W
    W -- "resposta.pronta" --> RX(["respostas.exchange"])
    RX --> RQ[["respostas.queue"]]
    RQ -- "@RabbitListener" --> G
    G -- "SSE /api/stream (event: resposta)" --> R
```

| Módulo | Tecnologia | Papel |
|---|---|---|
| `gateway/` | Spring Boot 4.1.3, Spring Security (JWT HS256), Spring AMQP | API REST, autenticação, publica perguntas, consome respostas, SSE |
| `worker/` | Spring Boot 4.1.3 sem servidor web, Spring AI 2.1.0 + OpenAI | consome perguntas, chama a IA com retry, publica respostas |
| `frontend/` | Vite, React, TypeScript, `@microsoft/fetch-event-source` | login, chat, recebimento das respostas em tempo real |
| RabbitMQ | `rabbitmq:4-management` | broker (filas duráveis) |

## 2. Como rodar com Docker

Pré-requisitos: Docker com Compose v2 e uma chave de API da OpenAI (opcional para ver o fluxo, ver abaixo).

```bash
cp .env.example .env          # edite e preencha OPENAI_API_KEY
docker compose up --build
```

- Aplicação: <http://localhost:3000> (usuário de demonstração: `aluno` / `aluno123`, ou crie uma conta na tela de login)
- Painel do RabbitMQ: <http://localhost:15672> (usuário/senha: `RABBITMQ_USER`/`RABBITMQ_PASS`, padrão `tutoria`/`tutoria`)
- Mais workers em paralelo: `docker compose up --build --scale worker=3`
- Porta 8080 ocupada? Defina `GATEWAY_PORT=8081` no `.env` (só afeta a porta publicada no host; o front-end acessa o gateway pela rede interna).
- Sem `OPENAI_API_KEY`: tudo sobe normalmente, mas o worker responde com `status: ERRO` e uma mensagem
  amigável explicando que a chave da OpenAI não está configurada.

Somente o front-end (porta 3000) fica exposto na rede; RabbitMQ e gateway publicam portas apenas em `127.0.0.1`.

## 3. Como rodar em desenvolvimento

Requisitos: JDK 21+, Maven 3.9+, Node.js e npm.

```bash
docker compose up rabbitmq                          # só o broker (5672 e 15672 em 127.0.0.1)

cd gateway && mvn spring-boot:run                   # http://localhost:8080
cd worker  && OPENAI_API_KEY=sk-... mvn spring-boot:run   # sem porta HTTP

cd frontend && npm install && npm run dev           # http://localhost:5173
```

Os padrões dos `application.yml` já apontam para `localhost:5672` com `tutoria`/`tutoria`. O Vite faz proxy de
`/api` para `http://localhost:8080` (`frontend/vite.config.ts`), inclusive do SSE.

## 4. Requisitos da especificação: onde estão no código

| Requisito | Onde |
|---|---|
| 1.1 Consumo da fila de perguntas | `worker/src/main/java/br/uff/tutoria/worker/PerguntaListener.java` (`@RabbitListener` em `perguntas.queue`, prefetch 1, concorrência configurável) |
| 1.2 Extração de pergunta, `correlationId` e `userId` | `PerguntaListener.receber` + record `worker/.../PerguntaMessage.java` (mensagem inválida vai para a DLQ) |
| 1.3 Enriquecimento do prompt | `worker/.../PromptTutor.java` (prefixo literal da especificação) |
| 1.4 Chamada via Spring AI | `worker/.../TutorService.java` (`ChatClient`), `worker/.../AiConfig.java`, starter `spring-ai-starter-model-openai` em `worker/pom.xml` |
| 1.5 Retry: 2 s, 3 tentativas, só falhas transitórias | `TutorService` (`RetryTemplate`), `worker/.../ClassificadorErro.java` (429, 408, 409, 5xx e I/O são transitórios; 401, 403, 400 e falta de crédito não), `worker/.../RetryProperties.java`, `tutoria.retry.*` em `worker/src/main/resources/application.yml` |
| 1.6 Publicação da resposta | `worker/.../RespostaPublisher.java` (persistente, aguarda o publisher confirm; falha vira DLQ) |
| 3.1 Gateway consome as respostas | `gateway/src/main/java/br/uff/tutoria/gateway/messaging/RespostaListener.java` |
| 3.2 Entrega ao cliente certo | `RespostaListener` (checa o dono) + `gateway/.../pergunta/CorrelacaoRegistry.java` |
| 3.3 Envio por SSE | `gateway/.../stream/SseRegistry.java`, `gateway/.../stream/StreamController.java` (`GET /api/stream`), cliente em `frontend/src/hooks/useRespostasStream.ts` |
| 3.4 Encerramento do emitter | Adaptado: um stream por usuário, que não é completado a cada resposta (ver seção 6) |
| Desacoplamento gateway/worker | `gateway/pom.xml` não tem Spring AI; `worker/pom.xml` exclui servidor web; só trocam mensagens JSON |
| Filas duráveis, mensagens persistentes, publisher confirms | `gateway/.../config/AmqpConfig.java` e `worker/.../AmqpConfig.java` (declaração idêntica); `PerguntaPublisher.java` e `RespostaPublisher.java`; `publisher-confirm-type: correlated`, `publisher-returns` e `mandatory` nos dois `application.yml`; volume `rabbitmq-data` no `docker-compose.yml` |
| Jackson dos dois lados, type ids `pergunta`/`resposta` | `JacksonJsonMessageConverter` com `idClassMapping` em ambos os `AmqpConfig.java`; nomes em `Topologia.java`; testes `worker/.../MensagensJsonTest.java` e `gateway/.../config/AmqpConfigTest.java` |
| JWT também no SSE | `gateway/.../config/SecurityConfig.java` (`/api/stream` exige Bearer); o front usa `fetch-event-source`, que permite o header `Authorization` (o `EventSource` nativo não permite) |
| Isolamento por usuário | `userId` vem do subject do JWT (`PerguntaController`/`PerguntaService`), nunca do corpo; `SseRegistry` entrega só aos emitters do dono; `RespostaListener` descarta se o dono diverge |

## 5. Contrato de mensagens

Cabeçalho AMQP `__TypeId__` é `pergunta` ou `resposta` (nunca nome de classe, pois os pacotes dos módulos diferem).
Datas em ISO-8601. A propriedade AMQP `correlationId` repete o `correlationId` do payload. Mensagens são persistentes (`deliveryMode=2`).

`PerguntaMessage` (gateway → `perguntas.exchange`, chave `pergunta.nova`):

```json
{ "correlationId": "uuid", "userId": "aluno", "pergunta": "O que é escopo?", "criadaEm": "2026-11-24T16:00:00Z" }
```

`RespostaMessage` (worker → `respostas.exchange`, chave `resposta.pronta`; `status` é `CONCLUIDA` ou `ERRO`):

```json
{ "correlationId": "uuid", "userId": "aluno", "pergunta": "O que é escopo?",
  "resposta": "texto em markdown (null se ERRO)", "status": "CONCLUIDA", "erro": null,
  "tentativas": 1, "respondidaEm": "2026-11-24T16:00:07Z" }
```

| Tipo | Nome | Durável | Detalhes |
|---|---|---|---|
| exchange direct | `perguntas.exchange` | sim | binding `pergunta.nova` → `perguntas.queue` |
| queue | `perguntas.queue` | sim | `x-dead-letter-exchange=perguntas.dlx`, `x-dead-letter-routing-key=perguntas.dlq` |
| exchange direct | `perguntas.dlx` | sim | binding `perguntas.dlq` → `perguntas.dlq` |
| queue | `perguntas.dlq` | sim | mensagens rejeitadas ou inválidas |
| exchange direct | `respostas.exchange` | sim | binding `resposta.pronta` → `respostas.queue` |
| queue | `respostas.queue` | sim | consumida pelo gateway |

Os dois módulos declaram a topologia de forma idêntica (argumentos diferentes causariam `PRECONDITION_FAILED`).
Os listeners usam ack automático, `prefetch: 1` e `default-requeue-rejected: false`: uma falha vai para a DLQ, nunca fica em loop.

API HTTP do gateway (erros em `ProblemDetail`, RFC 9457): `POST /api/auth/registrar`, `POST /api/auth/login`,
`POST /api/perguntas` (`202` com `correlationId`), `GET /api/stream` (SSE: eventos `conectado`, `resposta` e `substituido`, comentário `: ping` a cada 20 s).

## 6. Decisões de projeto

- **Um stream SSE por usuário, multiplexando respostas por `correlationId`.** O passo 3.4 da especificação chama
  `complete()` no emitter após cada resposta, o que só serve a um stream por pergunta. Aqui o mesmo stream recebe várias respostas
  ao longo do tempo (e de várias abas), então o emitter não é completado a cada resposta; ele termina quando o JWT expira
  (o cliente reconecta, recebe 401 e faz logout), por desconexão ou por erro. Respostas para um usuário sem stream aberto ficam num buffer limitado (20, TTL de 10 min) e saem na próxima conexão.
- **Verificação de dono "fail closed".** `RespostaListener` só entrega se o `correlationId` é conhecido e o dono registrado
  coincide com o `userId` da mensagem; caso contrário, descarta (inclusive respostas de antes de um reinício do gateway).
- **Chave JWT por boot** quando `JWT_SECRET` é vazio: nenhum segredo no repositório. Como os usuários também ficam em memória, reiniciar o gateway significa fazer login de novo.
- **Spring AI 2.1 não tem `TransientAiException`** no classpath (usa o SDK `openai-java`). Por isso os erros são classificados pelo status HTTP / exceções de I/O em `ClassificadorErro`.
- **Retry do SDK desligado** (`spring.ai.openai.max-retries: 0`) para que apenas o retry explícito do `TutorService` atue, sem multiplicar tentativas.
- **Teto de custo:** `max-completion-tokens` (`OPENAI_MAX_TOKENS`, padrão 1500).
- **Rate limits:** perguntas por usuário (5/min) e globais (30/min); login por usuário+IP (10/min) e registro por IP (20/min); excesso devolve `429` com `Retry-After`. O login não é limitado só por IP porque no Docker Desktop (macOS) todos os clientes chegam ao nginx com o mesmo IP, e um limite só por IP bloquearia todo mundo.
- **Limite de streams SSE por usuário** (5): ao abrir o sexto, o mais antigo recebe `event: substituido` e é encerrado; essa aba para de reconectar e avisa o usuário (sem logout). Recarregar a página nunca bloqueia o usuário.
- **Envio SSE fora do lock:** o registro tira um snapshot dos emitters sob o lock e escreve fora dele, para que um cliente lento não atrase os demais.
- **Falha de IA não gera DLQ:** esgotadas as tentativas (ou erro não transitório), o worker publica uma resposta `ERRO` amigável e dá ack. A DLQ é reservada a mensagens inválidas e falhas de publicação.

## 7. Segurança

Protegido:
- Senhas com BCrypt; JWT HS256 (emissor `sistema-tutoria`, validade 3600 s, sem tolerância de relógio); todas as rotas, inclusive o SSE, exigem Bearer, exceto login e registro.
- `userId` sempre derivado do token; entrega e verificação de dono impedem que um usuário veja respostas de outro.
- Rate limits (usuário, global, IP), validação de entrada (pergunta de 1 a 2000 caracteres, username 3 a 32 caracteres), teto de tokens da OpenAI e limite de streams.
- RabbitMQ e gateway publicados apenas em `127.0.0.1`; nginx sobrescreve `X-Forwarded-For`, então o IP usado no rate limit não é forjável pelo cliente; containers Java rodam com usuário não root; erros nunca expõem a chave da OpenAI nem stack traces.
- Sem segredo padrão público: chave JWT aleatória se `JWT_SECRET` estiver vazio.

Compromissos aceitos (projeto acadêmico):
- Usuários só em memória (somem no reinício) e **registro aberto** (limitado por IP).
- **Usuário semente** `aluno`/`aluno123`, para demonstração; em produção deveria ser removido ou configurado (`TUTORIA_SEED_USERNAME`/`TUTORIA_SEED_PASSWORD`).
- Token JWT guardado em `sessionStorage` (exposto a XSS, mas não persiste entre abas fechadas).
- Sem revogação no logout: o token continua válido até expirar.
- Sem TLS: em produção, colocar atrás de um proxy HTTPS.
- Entrega SSE at-most-once: uma resposta pode se perder se a conexão cair sem o servidor perceber.

## 8. Testes

```bash
cd gateway && mvn verify          # unitários + integração (sem broker real)
cd worker  && mvn verify
cd frontend && npm run build && npm run lint   # tsc + vite build, oxlint
```

Cobertura automatizada: serialização JSON e type ids, topologia, classificação de erros e retry do worker, publicação com
confirm, listener (mensagem inválida vai para a DLQ), rate limiter, registro SSE (isolamento, buffer, limite), listener de respostas
(descarte por dono divergente), JWT e fluxo HTTP do gateway (`GatewayIntegrationTest`).

Verificações manuais ponta a ponta realizadas com a stack em Docker:
- Fluxo completo pelo nginx (`localhost:3000`): login, pergunta, resposta por SSE.
- Isolamento: um segundo usuário (bob) conectado não recebeu a resposta da pergunta do `aluno`.
- Durabilidade: com o worker parado, a pergunta ficou na fila; o RabbitMQ foi reiniciado e a pergunta sobreviveu e foi respondida quando o worker voltou.
- DLQ: mensagem malformada publicada em `perguntas.exchange` terminou em `perguntas.dlq`, sem loop.

## 9. Configuração

Variáveis lidas pelo `docker-compose.yml` (podem ficar no `.env`):

| Variável | Padrão | Uso |
|---|---|---|
| `RABBITMQ_USER` / `RABBITMQ_PASS` | `tutoria` / `tutoria` | credenciais do broker, repassadas a gateway e worker |
| `JWT_SECRET` | vazio (chave aleatória por boot) | segredo HS256, mínimo 32 bytes |
| `GATEWAY_PORT` | `8080` | porta do gateway publicada em `127.0.0.1` |
| `OPENAI_API_KEY` | vazio (o compose usa `sk-nao-configurada`) | chave da OpenAI |
| `OPENAI_MODEL` | `gpt-4.1-mini` | modelo |
| `OPENAI_MAX_TOKENS` | `1500` | máximo de tokens gerados por resposta |
| `WORKER_CONCURRENCY` | `2` | consumidores por instância do worker |
| `CORS_ORIGINS` | `http://localhost:5173,http://localhost:3000` | origens CORS do gateway (no compose o valor é fixo; a variável vale ao rodar o gateway fora do Docker) |

Propriedades `tutoria.*` (nos `application.yml`):

| Propriedade | Padrão | Módulo |
|---|---|---|
| `tutoria.jwt.secret` / `issuer` / `ttl-seconds` | `${JWT_SECRET:}` / `sistema-tutoria` / `3600` | gateway |
| `tutoria.cors.origins` | `${CORS_ORIGINS:...}` | gateway |
| `tutoria.users.seed-username` / `seed-password` | `aluno` / `aluno123` (`TUTORIA_SEED_USERNAME`/`TUTORIA_SEED_PASSWORD`) | gateway |
| `tutoria.rate-limit.perguntas-por-minuto` | `5` (`TUTORIA_RATE_LIMIT_PERGUNTAS_POR_MINUTO`) | gateway |
| `tutoria.rate-limit.global-perguntas-por-minuto` | `30` (`TUTORIA_RATE_LIMIT_GLOBAL_PERGUNTAS_POR_MINUTO`) | gateway |
| `tutoria.rate-limit.login-por-minuto` | `10` por usuário+IP (`TUTORIA_RATE_LIMIT_LOGIN_POR_MINUTO`) | gateway |
| `tutoria.rate-limit.registro-por-minuto-ip` | `20` por IP (`TUTORIA_RATE_LIMIT_REGISTRO_POR_MINUTO_IP`) | gateway |
| `tutoria.publicacao.timeout-ms` | `5000` (sem confirm do broker, `503`) | gateway |
| `tutoria.sse.heartbeat-ms` / `max-streams-por-usuario` | `20000` / `5` | gateway |
| `tutoria.worker.concurrency` | `${WORKER_CONCURRENCY:2}` | worker |
| `tutoria.retry.max-tentativas` / `intervalo-ms` | `3` / `2000` | worker |
| `spring.ai.openai.chat.max-completion-tokens` | `${OPENAI_MAX_TOKENS:1500}` | worker |
| `spring.ai.openai.timeout` | `60s` | worker |

## 10. Estrutura do repositório

```
sistema-tutoria/
├── docker-compose.yml        # rabbitmq, gateway, worker, frontend
├── .env.example              # variáveis do compose
├── gateway/                  # Spring Boot (HTTP, JWT, AMQP, SSE)
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/                  # main/java/br/uff/tutoria/gateway/{auth,config,messaging,pergunta,stream,web}
├── worker/                   # Spring Boot sem web (AMQP + Spring AI)
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/                  # main/java/br/uff/tutoria/worker
└── frontend/                 # Vite + React + TypeScript
    ├── Dockerfile
    ├── nginx.conf            # serve o build e faz proxy de /api (inclui SSE)
    └── src/                  # components/, hooks/, api.ts, auth.ts
```
