import { useCallback, useState } from 'react'
import type { Pergunta, Resposta } from '../types'

/**
 * Lista de perguntas indexada por correlationId. Todas as atualizações são
 * funcionais, então a ordem de chegada entre o POST e o SSE não importa:
 *  - resposta antes do POST resolver → o item já nasce concluído e o `registrar` o preserva;
 *  - resposta repetida (flush na reconexão) → ignorada se o item já está finalizado;
 *  - resposta de id desconhecido (outra aba) → aparece usando o campo `pergunta` do payload.
 */
export function usePerguntas() {
  const [itens, setItens] = useState<Pergunta[]>([])

  const registrar = useCallback((correlationId: string, pergunta: string) => {
    setItens((atual) =>
      atual.some((i) => i.correlationId === correlationId)
        ? atual
        : [...atual, { correlationId, pergunta, status: 'ENFILEIRADA' }],
    )
  }, [])

  const receberResposta = useCallback((r: Resposta) => {
    const final: Pergunta = {
      correlationId: r.correlationId,
      pergunta: r.pergunta,
      status: r.status,
      resposta: r.resposta,
      erro: r.erro,
    }
    setItens((atual) => {
      const existente = atual.find((i) => i.correlationId === r.correlationId)
      if (!existente) return [...atual, final]
      if (existente.status !== 'ENFILEIRADA') return atual
      return atual.map((i) => (i === existente ? { ...final, pergunta: existente.pergunta } : i))
    })
  }, [])

  return { itens, registrar, receberResposta }
}
