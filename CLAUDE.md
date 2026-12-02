# OpenDelete — Arquitetura e Diretrizes (Galaxy S25 Ultra)

App Android nativo de uso pessoal para limpeza rápida da galeria no estilo Tinder:
arrastar para a esquerda marca para apagar, para a direita mantém. A exclusão efetiva
acontece em lote, pela Lixeira do sistema, com uma única confirmação.

Este arquivo é a referência para qualquer alteração (humano, Claude, Copilot ou outro agente).
Ler as seções 2 e 10 antes de mexer em código.

---

## 1. Stack e alvo

| Item | Escolha |
|---|---|
| Linguagem / UI | Kotlin 2.0.21, Jetpack Compose (BOM 2024.12.01), Material 3 |
| Tema | Escuro AMOLED, fundo `#000000` (já em `windowBackground`, sem flash branco) |
| SDK | `minSdk 33`, `targetSdk 35`, `compileSdk 35` |
| Build | AGP 8.7.3, Gradle 8.11.1 (Wrapper), KSP 2.0.21-1.0.28, JDK 17 |
| Persistência | Room 2.6.1 (KSP) + DataStore Preferences 1.1.1 |
| Imagens | Coil 3.0.4 (`coil-compose` + `coil-video`), **sem** módulo de rede |
| Ícones | `material-icons-core` (o `extended` foi removido para reduzir o APK) |
| Navegação | `navigation-compose` 2.8.4 |
| Arquitetura | MVVM, fluxo unidirecional (`StateFlow`), Coroutines |
| Background | WorkManager 2.9.1 (lembrete semanal local) |
| Pacote | `com.opendelete.app` (`applicationId` próprio, não conflita com o OpenRuler) |

---

## 2. Regra de Ouro — integridade dos arquivos (invariantes)

Qualquer alteração que viole um item abaixo deve ser rejeitada.

1. **Manter nunca escreve no arquivo.** "Manter" grava apenas uma linha no Room
   (`status = KEPT`). Nenhuma chamada a `ContentResolver.update/insert/delete`,
   `openOutputStream`, `File.*` ou `MediaStore.createWriteRequest`.
2. **Apagar é só um estado.** O swipe para a esquerda grava `QUEUED_FOR_DELETE` no Room.
   Nada é removido do aparelho nesse momento.
3. **Exclusão efetiva só por `MediaStore.createTrashRequest(contentResolver, uris, true)`**,
   em `data/media/MediaSource.kt` (`TrashRequester`), disparada pelo usuário na tela de
   Revisão do Lote. Proibido: `File.delete()`, `ContentResolver.delete()`, `createDeleteRequest()`.
4. **Só URIs vindas da MediaStore e da whitelist.** A lista enviada ao `createTrashRequest`
   é montada por `ReviewRepository.prepareTrashBatch`: IDs `QUEUED_FOR_DELETE` que **ainda existem**
   na MediaStore **e** pertencem a uma pasta permitida no momento do envio.
5. **Whitelist explícita de pastas por `BUCKET_ID`.** Excluídos sempre: pastas com qualquer
   segmento de `RELATIVE_PATH` iniciado por `.`, nomes iniciados por `.`, `IS_PENDING = 1`
   e MIME fora de `image/*` / `video/*` (`QueueLogic.isEligible`).
6. **Sem rede.** Nenhuma permissão `INTERNET` (removida no manifesto com `tools:node="remove"`).
   O CI falha se o APK final declarar `INTERNET` (passo "Verify APK permissions").
7. **Permissões declaradas:** `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `POST_NOTIFICATIONS` e
   `READ_MEDIA_VISUAL_USER_SELECTED` (só para detectar o acesso limitado, seção 7).
   O WorkManager adiciona permissões próprias ao manifesto final (por exemplo `WAKE_LOCK`,
   `RECEIVE_BOOT_COMPLETED`, `ACCESS_NETWORK_STATE`); nenhuma dá acesso à internet.
   A lista real é impressa no log do CI.
8. **Sem backup de dados do app** (`allowBackup="false"`).

---

## 3. Arquitetura

```
ui (Compose)  ──eventos──▶  ViewModel  ──chama──▶  ReviewRepository  ──▶  ReviewStore (Room) / MediaSource / SettingsStore
     ▲                         │
     └──── StateFlow<UiState> ◀┘
```

```
com.opendelete.app
├── OpenDeleteApp.kt              # Application: ImageLoader do Coil, canal de notificação
├── MainActivity.kt               # edge-to-edge, AppRoot
├── di/AppContainer.kt            # injeção manual (sem Hilt)
├── domain/                       # Kotlin puro, testável na JVM
│   ├── model/Models.kt           # MediaItem, Bucket, AppSettings, ReviewStatus, UndoAction, SortOrder, CycleStats
│   ├── QueueLogic.kt             # filtragem, ordenação, reconciliação, candidatos à Lixeira, UNDO_LIMIT
│   └── ReminderMath.kt           # atraso até o próximo lembrete
├── data/
│   ├── media/MediaSource.kt      # interface + MediaStoreSource + MediaUris + TrashRequester
│   ├── db/                       # Entities, Daos, AppDatabase
│   ├── prefs/SettingsStore.kt    # DataStore
│   ├── ReviewStore.kt            # interface + RoomReviewStore
│   └── ReviewRepository.kt       # fila, ações, undo, reconciliação, lote
├── ui/
│   ├── AppRoot.kt                # NavHost: onboarding, deck, review, settings
│   ├── MediaPermissions.kt, Format.kt, ImageRequests.kt
│   ├── theme/Theme.kt
│   ├── config/                   # ConfigViewModel e componentes (pastas, opções) compartilhados
│   ├── onboarding/OnboardingScreen.kt
│   ├── deck/                     # DeckViewModel, DeckScreen (inclui tela de conclusão), SwipeCard
│   ├── review/                   # ReviewViewModel, ReviewScreen
│   └── settings/SettingsScreen.kt
└── work/                         # WeeklyCheckWorker, ReminderScheduler, Notifications
```

---

## 4. Modelo de dados

### `ReviewedMediaEntity` (tabela `reviewed_media`)

| Coluna | Tipo | Observação |
|---|---|---|
| `mediaStoreId` | `Long` PK | `MediaStore._ID` |
| `bucketId` | `String` | pasta (estável) |
| `bucketName` | `String` | `BUCKET_DISPLAY_NAME` |
| `dateAdded` | `Long` | segundos |
| `sizeBytes` | `Long` | |
| `mimeType` | `String` | escolhe URI de imagem ou vídeo |
| `status` | `String` | `KEPT`, `QUEUED_FOR_DELETE`, `TRASHED` |
| `reviewedAt` | `Long` | epoch ms |

`UNREVIEWED` não é gravado: é a ausência de linha. Desfazer = apagar a linha.

### `UndoEntity` (tabela `undo_stack`)

`seq` (PK autoincremento), `mediaStoreId`, `action` (`KEEP` | `QUEUE_DELETE`), `createdAt`.
Máximo de 30 linhas (poda a cada inserção). Persiste entre aberturas. Itens enviados à Lixeira
saem da pilha (recuperação é pela Lixeira do sistema).

### DataStore (`settings`)

`selected_bucket_ids`, `include_videos`, `sort_order`, `onboarding_done`, `reminder_enabled`,
`reminder_day` (1 = segunda … 7 = domingo), `reminder_hour`, `reminder_minute`, `cycle_started_at`.

---

## 5. Algoritmos centrais

### 5.1 Montagem da fila (retomada automática)
1. Consulta `MediaStore.Files` (volume externo) nas pastas da whitelist, `IS_PENDING = 0`,
   imagens (+ vídeos se habilitado).
2. `QueueLogic.buildQueue`: descarta ocultos e todos os IDs presentes no Room (qualquer status),
   ordena por `DATE_ADDED` com desempate por `_ID`.
3. O Deck recarrega a cada `ON_START` (volta ao app) e quando mudam pastas, vídeos ou ordem.

### 5.2 Ações
- `keep` / `queueDelete` → upsert + push na pilha (transação).
- `undo` → pop; apaga a linha; o item volta ao topo da fila na tela.
- As gravações do Deck são serializadas por `Mutex`: o desfazer nunca roda antes da ação.
- Revisão: tocar alterna `QUEUED_FOR_DELETE` ↔ `KEPT`.

### 5.3 Reconciliação
Ao abrir o Deck, ao abrir a Revisão e antes de montar o lote: IDs `QUEUED_FOR_DELETE` ausentes
da MediaStore saem do Room e da pilha. `KEPT` e `TRASHED` não são tocados.

### 5.4 Envio do lote à Lixeira
1. `prepareTrashBatch` (reconcilia e revalida whitelist e existência).
2. `TrashRequester.create` → `PendingIntent` lançado com `StartIntentSenderForResult`.
3. `RESULT_OK` → `confirmTrashed` (status `TRASHED`, limpa a pilha desses IDs).
   Cancelado → nada muda.

"Ao encerrar a sessão": o Android não permite abrir a confirmação enquanto o app fecha.
Ao voltar (back) no Deck com fila > 0, aparece "Enviar X itens para a Lixeira agora?"; ao reabrir
o app, um banner lembra do lote pendente.

### 5.5 Ciclo e estatísticas
`cycle_started_at` é gravado ao concluir o onboarding. Estatísticas: revisados
(`reviewedAt >= início`), enviados à Lixeira e espaço liberado (soma de `sizeBytes` `TRASHED`).
"Zerar estatísticas do ciclo" na tela de conclusão reinicia a contagem.

---

## 6. UI e desempenho (120 Hz)

- **Swipe** (`SwipeCard.kt`): um único `awaitEachGesture`; offset em `Animatable`, lido só em
  `graphicsLayer`/`drawWithContent` (sem recomposição por quadro).
  Limiar 22% da largura ou fling > 1.200 dp/s; háptico `CLOCK_TICK` ao cruzar o limiar;
  saída `tween(110 ms, linear)`; retorno `tween(90 ms)`; overlay com alfa máximo 0,35.
- **Zoom:** 2 dedos = zoom/pan (1×–5×); com zoom ativo o swipe é desativado; toque duplo
  alterna 1× ↔ 2,5×. Acima de 1,5× carrega uma camada de 2× a resolução da tela
  (`ImageRequests.zoom`), sem nunca decodificar o original.
- **Decodificação:** `ImageRequests.deck` com `size(largura, altura da tela)` e `Precision.INEXACT`.
- **Pre-fetch:** próximas 4 com o mesmo pedido do card (mesma chave do cache de memória).
  O próximo item é desenhado por baixo do atual.
- **ImageLoader único:** cache de memória 25% do heap, sem cache de disco, sem rede.
- **Vídeos:** primeiro quadro (`coil-video`) + selo de duração; sem reprodução.
- **Revisão:** `LazyVerticalGrid` 3 colunas, miniaturas de 256 px.

---

## 7. Permissões e acesso parcial

- Pede `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` e (Android 14+) `READ_MEDIA_VISUAL_USER_SELECTED`.
- Acesso total = `READ_MEDIA_IMAGES` concedida. Acesso limitado é detectado e a tela orienta a
  liberar o acesso total nas configurações do app.
- `POST_NOTIFICATIONS` só é pedida ao ativar o lembrete.

---

## 8. Lembrete semanal

`PeriodicWorkRequest` de 7 dias, `initialDelay` por `ReminderMath`, política
`CANCEL_AND_REENQUEUE`. O worker conta itens não revisados nas pastas selecionadas e só notifica
se houver algum. "Verificar agora" (Configurações) roda a mesma verificação imediatamente.
O horário pode atrasar alguns minutos (Doze / otimização de bateria).

---

## 9. Testes (JVM, rodam no CI antes do build)

- `QueueLogicTest`: ocultos, whitelist, pendentes, MIME, revisados, ordenação, ausentes, candidatos.
- `ReviewRepositoryTest` (fakes em memória): retomada com fotos novas, Manter sem tocar na mídia,
  desfazer Apagar/Manter, limite 30, reconciliação, revalidação do lote, `TRASHED` só após
  confirmação, alternância na revisão, reset só de `KEPT`, estatísticas.
- `ReminderMathTest`: mesmo dia, horário passado, horário exato, outro dia.

Limite: a poda da pilha no Room é SQL (`UndoDao.prune`); o teste valida o contrato no fake.

---

## 10. Build, assinatura e CI

- CI (`.github/workflows/build-apk.yml`): testes → `assembleDebug` → checagem de `INTERNET` →
  release `latest-apk` (`OpenDelete-S25Ultra.apk`) e artefato. O APK **não** é commitado no repositório.
- Gradle Wrapper versionado (gerado pelo CI na Etapa 0).
- Assinatura estável: `keystore/opendelete-debug.keystore.b64` (senha pública `android`), só para teste.
- `versionCode` = número da execução do workflow.
- Kotlin DSL: usar `import java.util.Base64` no topo do `build.gradle.kts`.
- Build local no Windows: o `gradlew.bat` falha se o caminho tiver `&` (ex.: pasta do OneDrive
  "International Flavors & Fragrances Inc"). Alternativa sem mover a pasta:
  `subst O: "<caminho da pasta>"` e rodar `O:\gradlew.bat assembleDebug` a partir de `O:\`.

---

## 11. Estado das etapas

| Etapa | Entrega | Estado |
|---|---|---|
| 0. Toolchain | Gradle, Wrapper, assinatura, CI | Concluída (CI verde) |
| 1. Domínio e dados | Room, DataStore, MediaStore, fila, undo, reconciliação, testes | Código entregue |
| 2. Onboarding | Permissão (incl. acesso limitado), pastas, vídeos, ordem | Código entregue |
| 3. Deck | Swipe, botões, undo, pre-fetch, zoom, topo e pill da Lixeira | Código entregue |
| 4. Revisão e Lixeira | Grade, resgate, `createTrashRequest`, aviso ao sair | Código entregue |
| 5. Conclusão e semanal | Tela "100% em dia", estatísticas, WorkManager | Código entregue |
| 6. Configurações | Pastas, vídeos, ordem, lembrete, reset de mantidas | Código entregue |

Etapas 1–6 foram entregues num único pacote sem compilação local; a validação é o CI e o uso no aparelho.

## 12. Pontos a validar no aparelho

- Se os itens enviados por `createTrashRequest` aparecem na Lixeira do app Galeria da Samsung
  (testar com uma foto descartável antes do uso real).
- Lotes grandes (500+ itens) num único pedido.
- Fluidez do swipe e memória com fotos de 200 MP; atraso real do lembrete.

## 13. Convenções

- Identificadores em inglês; textos da UI e comentários em português.
- Sem bibliotecas além da seção 1 sem justificar aqui.
- Toda mudança de regra de fila/estado exige teste correspondente.
