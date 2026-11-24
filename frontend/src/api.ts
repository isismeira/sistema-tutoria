import type { PerguntaCriada, ProblemDetail, TokenResponse } from './types'

/** Erro HTTP com a mensagem do ProblemDetail (`detail`, senão `title`). */
export class ApiError extends Error {
  status: number
  retryAfter?: number

  constructor(status: number, message: string, retryAfter?: number) {
    super(message)
    this.status = status
    this.retryAfter = retryAfter
  }
}

async function request<T>(path: string, body: unknown, token?: string): Promise<T> {
  let res: Response
  try {
    res = await fetch(path, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, 'Não foi possível contatar o servidor. Verifique sua conexão.')
  }

  if (!res.ok) {
    const problem: ProblemDetail = await res.json().catch(() => ({}))
    const retry = Number(res.headers.get('Retry-After'))
    throw new ApiError(
      res.status,
      problem.detail || problem.title || `Erro inesperado (HTTP ${res.status}).`,
      retry > 0 ? retry : undefined,
    )
  }
  return res.json() as Promise<T>
}

export const login = (username: string, password: string) =>
  request<TokenResponse>('/api/auth/login', { username, password })

export const registrar = (username: string, password: string) =>
  request<TokenResponse>('/api/auth/registrar', { username, password })

export const enviarPergunta = (token: string, pergunta: string) =>
  request<PerguntaCriada>('/api/perguntas', { pergunta }, token)
