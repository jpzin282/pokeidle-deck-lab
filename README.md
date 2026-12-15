# PokeIdle Deck Lab

Aplicativo Android experimental, separado do PokeIdle Deck estável.

## Objetivo
Testar arquiteturas de sessões para manter quatro contas independentes de PokeIdle ativas em Android com pouca memória, medindo estabilidade, RAM, CPU/GPU e latência.

## Base importada
- Origem: https://github.com/jpzin282/pokeidle-deck
- Branch: `fix/preserve-four-account-slots`
- Commit: `0ee8d0a1d1c9c99ec6239865c264be22bcb00d86`
- Base funcional com quatro espaços fixos de conta.

## Isolamento
- Release: `com.pokeidle.deck.lab`
- Debug: `com.pokeidle.deck.lab.debug`
- Banco Room: `deck-lab.db`
- Preferências e dados Gecko ficam no sandbox privado deste pacote.
- Não reutilizar assinatura ou secrets do app estável.

## Roteiro
1. Build reproduzível e telemetria de referência.
2. Auditoria do ciclo de vida das quatro GeckoSessions.
3. Comparação de views anexadas, ocultas e destacadas, medindo progresso real.
4. Protótipo alternativo WebView/Chromium em isolamento.
5. Testes de 30/60/120 minutos.

Nenhuma alteração será mesclada ao app estável sem comparação e aprovação explícita.