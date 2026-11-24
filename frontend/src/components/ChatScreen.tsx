import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { ApiError, enviarPergunta } from '../api'
import { usePerguntas } from '../hooks/usePerguntas'
import { useRespostasStream } from '../hooks/useRespostasStream'
import type { Sessao } from '../auth'
import { ConnectionBadge } from './ConnectionBadge'
import { PerguntaItem } from './PerguntaItem'

const MAX_CHARS = 2000

function mensagemDeErro(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Erro inesperado ao enviar a pergunta.'
  if (err.status === 429) {
    const espera = err.retryAfter ? ` Tente novamente em ${err.retryAfter} s.` : ''
    return `${err.message}${espera}`
  }
  return err.message
}

export function ChatScreen({ sessao, onSair }: { sessao: Sessao; onSair: () => void }) {
  const { itens, registrar, receberResposta } = usePerguntas()
  // O stream abre assim que a tela monta, antes da primeira pergunta.
  const { status: conexao, substituido } = useRespostasStream(sessao.token, receberResposta, onSair)

  const [texto, setTexto] = useState('')
  const [enviando, setEnviando] = useState(false)
  const [aviso, setAviso] = useState<string | null>(null)
  const fimRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    fimRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' })
  }, [itens])

  const pergunta = texto.trim()
  const podeEnviar = pergunta.length > 0 && !enviando

  async function enviar() {
    if (!podeEnviar) return
    setEnviando(true)
    setAviso(null)
    try {
      const { correlationId } = await enviarPergunta(sessao.token, pergunta)
      registrar(correlationId, pergunta)
      setTexto('')
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) return onSair()
      setAviso(mensagemDeErro(err))
    } finally {
      setEnviando(false)
    }
  }

  function aoTeclar(e: KeyboardEvent<HTMLTextAreaElement>) {
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) {
      e.preventDefault()
      void enviar()
    }
  }

  return (
    <div className="chat">
      <header className="chat-header">
        <strong>Tutor CC</strong>
        <span className="spacer" />
        <ConnectionBadge status={conexao} />
        <span className="user">{sessao.username}</span>
        <button onClick={onSair}>Sair</button>
      </header>

      {substituido && (
        <div className="alert alert-warn banner" role="alert">
          <span>
            Esta aba foi desconectada porque você abriu o chat em muitas abas. Recarregue para reconectar.
          </span>
        </div>
      )}

      <section className="messages" aria-live="polite">
        {itens.length === 0 && (
          <p className="muted empty">Faça sua primeira pergunta sobre Ciência da Computação.</p>
        )}
        {itens.map((item) => (
          <PerguntaItem key={item.correlationId} item={item} />
        ))}
        <div ref={fimRef} />
      </section>

      <footer className="composer">
        {aviso && (
          <div className="alert alert-warn banner" role="alert">
            <span>{aviso}</span>
            <button className="link" onClick={() => setAviso(null)} aria-label="Fechar aviso">
              ×
            </button>
          </div>
        )}
        <textarea
          value={texto}
          onChange={(e) => setTexto(e.target.value)}
          onKeyDown={aoTeclar}
          maxLength={MAX_CHARS}
          rows={3}
          placeholder="Digite sua pergunta… (Ctrl/Cmd + Enter envia)"
          aria-label="Pergunta"
        />
        <div className="composer-bar">
          <span className="muted">{texto.length}/{MAX_CHARS}</span>
          <button className="primary" onClick={enviar} disabled={!podeEnviar}>
            {enviando ? 'Enviando…' : 'Enviar'}
          </button>
        </div>
      </footer>
    </div>
  )
}
