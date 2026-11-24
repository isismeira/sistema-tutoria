// Espelha o contrato do gateway (.workflow/scratch/contract.md).

export interface TokenResponse {
  token: string
  tokenType: string
  expiresIn: number
  username: string
}

export interface PerguntaCriada {
  correlationId: string
  status: 'ENFILEIRADA'
  criadaEm: string
}

/** Payload do evento SSE `resposta` (RespostaMessage). */
export interface Resposta {
  correlationId: string
  userId: string
  pergunta: string
  resposta: string | null
  status: 'CONCLUIDA' | 'ERRO'
  erro: string | null
  tentativas: number
  respondidaEm: string
}

/** Payload do evento SSE `substituido`: o servidor encerrou este stream por excesso de abas. */
export interface Substituido {
  motivo: string
}

/** Item exibido no chat: começa ENFILEIRADA e vira CONCLUIDA ou ERRO. */
export interface Pergunta {
  correlationId: string
  pergunta: string
  status: 'ENFILEIRADA' | 'CONCLUIDA' | 'ERRO'
  resposta?: string | null
  erro?: string | null
}

export type StatusConexao = 'conectando' | 'conectado' | 'reconectando' | 'desconectado'

/** Corpo de erro RFC 9457 (ProblemDetail). */
export interface ProblemDetail {
  title?: string
  detail?: string
  status?: number
}
