import { useCallback, useEffect, useState } from 'react'
import type { TokenResponse } from './types'

export interface Sessao {
  token: string
  username: string
}

const CHAVE = 'tutoria.sessao'

/** Lê o campo `exp` (segundos desde a época) do payload do JWT. */
export function expiracaoMs(token: string): number | null {
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const { exp } = JSON.parse(atob(payload))
    return typeof exp === 'number' ? exp * 1000 : null
  } catch {
    return null
  }
}

function lerSessao(): Sessao | null {
  try {
    const bruto = sessionStorage.getItem(CHAVE)
    if (!bruto) return null
    const sessao = JSON.parse(bruto) as Sessao
    const exp = expiracaoMs(sessao.token)
    return exp !== null && exp > Date.now() ? sessao : null
  } catch {
    return null
  }
}

/** Sessão em estado React + sessionStorage, com logout automático na expiração do JWT. */
export function useAuth() {
  const [sessao, setSessao] = useState<Sessao | null>(lerSessao)

  const entrar = useCallback((t: TokenResponse) => {
    const nova = { token: t.token, username: t.username }
    sessionStorage.setItem(CHAVE, JSON.stringify(nova))
    setSessao(nova)
  }, [])

  const sair = useCallback(() => {
    sessionStorage.removeItem(CHAVE)
    setSessao(null)
  }, [])

  useEffect(() => {
    if (!sessao) return
    const exp = expiracaoMs(sessao.token)
    if (exp === null) return
    // setTimeout estoura acima de ~24 dias; o TTL real é 1 h, mas limitamos por segurança.
    const espera = Math.min(Math.max(exp - Date.now(), 0), 2 ** 31 - 1)
    const timer = setTimeout(sair, espera)
    return () => clearTimeout(timer)
  }, [sessao, sair])

  return { sessao, entrar, sair }
}
