import { useAuth } from './auth'
import { AuthScreen } from './components/AuthScreen'
import { ChatScreen } from './components/ChatScreen'

export default function App() {
  const { sessao, entrar, sair } = useAuth()
  // key = token: cada login monta um chat novo (estado e stream limpos).
  return sessao ? <ChatScreen key={sessao.token} sessao={sessao} onSair={sair} /> : <AuthScreen onAutenticado={entrar} />
}
