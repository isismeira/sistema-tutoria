import { useEffect, useRef, useState } from 'react'
import { fetchEventSource } from '@microsoft/fetch-event-source'
import type { Resposta, StatusConexao } from '../types'

const ESPERA_INICIAL_MS = 1000
const ESPERA_MAXIMA_MS = 10000

class ErroFatal extends Error {}
/** O servidor encerrou este stream por excesso de abas: parar de vez, sem retry e sem logout. */
class ErroSubstituido extends Error {}

export interface EstadoStream {
  status: StatusConexao
  /** true quando o servidor desconectou esta aba (evento `substituido`). */
  substituido: boolean
}

/**
 * Mantém o SSE `/api/stream` aberto enquanto houver token.
 * Reconecta com backoff (1 s → 10 s); 401/403 é fatal e dispara `onNaoAutorizado`.
 * O evento `substituido` (aba excedente) encerra de vez: status `desconectado`, sem retry e sem logout.
 */
export function useRespostasStream(
  token: string,
  onResposta: (r: Resposta) => void,
  onNaoAutorizado: () => void,
): EstadoStream {
  const [status, setStatus] = useState<StatusConexao>('conectando')
  const [substituido, setSubstituido] = useState(false)

  // Refs evitam reabrir a conexão quando os callbacks mudam de identidade.
  const aoResponder = useRef(onResposta)
  const aoNegar = useRef(onNaoAutorizado)
  useEffect(() => {
    aoResponder.current = onResposta
    aoNegar.current = onNaoAutorizado
  })

  useEffect(() => {
    const controller = new AbortController()
    let espera = ESPERA_INICIAL_MS

    fetchEventSource('/api/stream', {
      headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
      openWhenHidden: true,
      signal: controller.signal,

      async onopen(res) {
        if (res.status === 401 || res.status === 403) throw new ErroFatal('Não autorizado')
        if (!res.ok || !res.headers.get('content-type')?.startsWith('text/event-stream')) {
          throw new Error(`Falha ao abrir o stream (HTTP ${res.status})`)
        }
        espera = ESPERA_INICIAL_MS
        setStatus('conectado')
      },

      onmessage(ev) {
        if (ev.event === 'substituido') throw new ErroSubstituido('Aba substituída pelo servidor')
        try {
          if (ev.event === 'conectado') setStatus('conectado')
          else if (ev.event === 'resposta') aoResponder.current(JSON.parse(ev.data) as Resposta)
        } catch (e) {
          console.error('Evento SSE inválido', ev, e)
        }
      },

      // Se o servidor encerrar o stream, a lib NÃO reconecta sozinha: lançar aciona o onerror.
      onclose() {
        throw new Error('Stream encerrado pelo servidor')
      },

      onerror(err) {
        if (err instanceof ErroFatal || err instanceof ErroSubstituido) throw err
        setStatus('reconectando')
        const atual = espera
        espera = Math.min(espera * 2, ESPERA_MAXIMA_MS)
        return atual
      },
    }).catch((err) => {
      if (err instanceof ErroFatal) {
        setStatus('desconectado')
        aoNegar.current()
      } else if (err instanceof ErroSubstituido) {
        setStatus('desconectado')
        setSubstituido(true)
      }
    })

    return () => controller.abort()
  }, [token])

  return { status, substituido }
}
