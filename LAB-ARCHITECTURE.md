# Plano técnico — Deck Lab

## Fase 0 — Base isolada
- [x] Registrar a origem funcional com quatro slots.
- [ ] Importar o código-fonte Android completo.
- [ ] Separar Application ID, banco, preferências e ID da extensão.
- [ ] Confirmar build Debug e Release no Actions.

## Fase 1 — Auditoria de ciclo de vida
Inspecionar criação, abertura, anexação, foco, suspensão, recuperação e fechamento de cada GeckoSession. Instrumentar por conta: identidade da sessão, estado open/closed, heartbeat, WebSocket, progresso do jogo, reloads e pressão de memória.

## Fase 2 — Host GeckoView
Comparar view focada, anexada fora da tela, oculta e destacada. Cada variante precisa provar progresso do jogo e conectividade, não apenas manter GeckoSession aberta.

## Fase 3 — Engine alternativa
Avaliar Android WebView/Chromium em protótipo isolado. Verificar isolamento de perfis/cookies, login Google, persistência, extensões e quantidade real de processos.

## Fase 4 — Avaliação
Testes equivalentes de 30/60/120 minutos. Registrar PSS por processo, memória total, CPU/GPU, latência input→resposta, heartbeat, WebSocket, progresso e recuperação.

## Regras
- Não limpar nem migrar dados do app estável.
- Não compartilhar applicationId, keystore, banco ou perfil.
- Não considerar uma sessão saudável apenas porque a página carregou.
- Evitar reload contínuo: recuperação com backoff e limite.
