import { useState, type SubmitEvent } from 'react'
import { ApiError, login, registrar } from '../api'
import type { TokenResponse } from '../types'

type Aba = 'entrar' | 'criar'

const USUARIO_RE = /^[a-zA-Z0-9_.-]{3,32}$/

function validar(aba: Aba, username: string, password: string) {
  const erros: { username?: string; password?: string } = {}
  if (aba === 'criar') {
    if (!USUARIO_RE.test(username)) {
      erros.username = 'Use de 3 a 32 caracteres: letras, números, ponto, hífen ou sublinhado.'
    }
    if (password.length < 6) erros.password = 'A senha deve ter pelo menos 6 caracteres.'
  } else {
    if (!username.trim()) erros.username = 'Informe o usuário.'
    if (!password) erros.password = 'Informe a senha.'
  }
  return erros
}

export function AuthScreen({ onAutenticado }: { onAutenticado: (t: TokenResponse) => void }) {
  const [aba, setAba] = useState<Aba>('entrar')
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [tentou, setTentou] = useState(false)
  const [erroServidor, setErroServidor] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)

  const erros = tentou ? validar(aba, username, password) : {}

  function trocarAba(nova: Aba) {
    setAba(nova)
    setTentou(false)
    setErroServidor(null)
  }

  async function enviar(e: SubmitEvent<HTMLFormElement>) {
    e.preventDefault()
    setTentou(true)
    setErroServidor(null)
    const nome = username.trim()
    if (Object.keys(validar(aba, nome, password)).length > 0) return

    setEnviando(true)
    try {
      const token = await (aba === 'entrar' ? login : registrar)(nome, password)
      onAutenticado(token)
    } catch (err) {
      setErroServidor(err instanceof ApiError ? err.message : 'Erro inesperado.')
      setEnviando(false)
    }
  }

  return (
    <main className="auth">
      <h1>Tutor de Ciência da Computação</h1>
      <p className="muted">Tire dúvidas e receba respostas do tutor em tempo real.</p>

      <div className="tabs" role="tablist">
        <button role="tab" aria-selected={aba === 'entrar'} onClick={() => trocarAba('entrar')}>
          Entrar
        </button>
        <button role="tab" aria-selected={aba === 'criar'} onClick={() => trocarAba('criar')}>
          Criar conta
        </button>
      </div>

      <form onSubmit={enviar} noValidate>
        <label>
          Usuário
          <input
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            autoComplete="username"
            autoCapitalize="none"
            aria-invalid={!!erros.username}
          />
          {erros.username && <span className="field-error">{erros.username}</span>}
        </label>
        <label>
          Senha
          <input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={aba === 'entrar' ? 'current-password' : 'new-password'}
            aria-invalid={!!erros.password}
          />
          {erros.password && <span className="field-error">{erros.password}</span>}
        </label>

        {erroServidor && <div className="alert alert-error" role="alert">{erroServidor}</div>}

        <button type="submit" className="primary" disabled={enviando}>
          {enviando ? 'Aguarde…' : aba === 'entrar' ? 'Entrar' : 'Criar conta'}
        </button>
      </form>

      <p className="muted hint">
        Usuário de demonstração: <code>aluno</code> / <code>aluno123</code>
      </p>
    </main>
  )
}
