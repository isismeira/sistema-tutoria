import Markdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import type { Pergunta } from '../types'

export function PerguntaItem({ item }: { item: Pergunta }) {
  return (
    <article className="qa">
      <div className="bubble question">{item.pergunta}</div>

      {item.status === 'ENFILEIRADA' && (
        <div className="bubble answer pending">
          <span className="spinner" aria-hidden="true" /> Aguardando o tutor…
        </div>
      )}

      {item.status === 'CONCLUIDA' && (
        <div className="bubble answer markdown">
          <Markdown remarkPlugins={[remarkGfm]}>{item.resposta ?? ''}</Markdown>
        </div>
      )}

      {item.status === 'ERRO' && (
        <div className="bubble answer alert alert-error" role="alert">
          <strong>O tutor não conseguiu responder.</strong>
          <div>{item.erro ?? 'Erro desconhecido.'}</div>
        </div>
      )}
    </article>
  )
}
