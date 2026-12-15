# Isolamento e assinatura

O pacote experimental terá applicationId distinto. Android mantém dados privados por pacote/UID, incluindo preferências, banco, cache e diretórios internos do GeckoView.

- Release: `com.pokeidle.deck.lab`
- Debug: `com.pokeidle.deck.lab.debug`
- Banco: `deck-lab.db`
- WebExtension: `restock-lab@pokeidle-deck.local`

Não copiar keystore, Base64, senhas, aliases ou secrets do repositório estável. O CI gera Release sem assinatura. Para instalar Release, configurar depois uma keystore exclusiva do Lab usando secrets LAB_RELEASE_*.

O app estável não será alterado por este repositório.
