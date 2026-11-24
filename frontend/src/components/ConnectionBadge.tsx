import type { StatusConexao } from '../types'

const ROTULOS: Record<StatusConexao, string> = {
  conectando: 'Conectando',
  conectado: 'Conectado',
  reconectando: 'Reconectando',
  desconectado: 'Desconectado',
}

export function ConnectionBadge({ status }: { status: StatusConexao }) {
  return (
    <span className={`badge badge-${status}`} role="status">
      <span className="dot" aria-hidden="true" />
      {ROTULOS[status]}
    </span>
  )
}
